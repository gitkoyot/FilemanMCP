package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The single gate between caller-supplied paths and the file system.
 *
 * <p>
 * Everything the server reads must come through {@link #resolve(String)}. The rules are:
 * <ol>
 * <li>the input is resolved against the configured root and normalised, which collapses
 * {@code ..} segments and turns an absolute input into itself;</li>
 * <li>the result must still start with the root — this rejects both {@code ../../etc/passwd}
 * and {@code /etc/passwd};</li>
 * <li>the real path (symlinks followed) must also start with the real root — this rejects
 * a symlink inside the log directory pointing outside of it.</li>
 * </ol>
 */
@Slf4j
@Component
public class LogPathResolver {

    private final Path root;

    // Not @RequiredArgsConstructor: the root is derived from the properties rather than
    // stored as given, and a misconfigured directory is worth warning about at startup.
    public LogPathResolver(LogsProperties properties) {
        this.root = properties.getDirectory().toAbsolutePath().normalize();
        if (!Files.isDirectory(this.root)) {
            log.warn("Configured log directory {} does not exist or is not a directory; "
                    + "log tools will fail until fileman.logs.directory points at a readable directory", this.root);
        }
    }

    /**
     * @return the absolute, normalised log root; never escaped by any operation. Kept as a
     * hand-written fluent accessor rather than {@code @Getter}, which would rename it to
     * {@code getRoot()} across every call site for no benefit.
     */
    public Path root() {
        return this.root;
    }

    /**
     * Fails fast when the configured root is unusable, so callers get a clear message
     * instead of an empty result set.
     */
    public void requireReadableRoot() {
        if (!Files.isDirectory(this.root)) {
            throw new LogAccessException("configured log directory does not exist or is not readable: " + this.root);
        }
    }

    /**
     * Resolves a caller-supplied relative path to a readable regular file inside the log
     * root.
     *
     * @param relativePath path relative to the configured log root, e.g. {@code app/app.log}
     * @return the absolute path of an existing regular file inside the root
     * @throws LogAccessException if the path is blank, escapes the root, or is not a
     *                            readable regular file
     */
    public Path resolve(String relativePath) {
        requireReadableRoot();
        if (relativePath == null || relativePath.isBlank()) {
            throw new LogAccessException("path must not be blank");
        }
        Path candidate = this.root.resolve(relativePath).normalize();
        if (!candidate.startsWith(this.root)) {
            throw new LogAccessException("path escapes the configured log directory: " + relativePath);
        }
        if (!Files.isRegularFile(candidate)) {
            throw new LogAccessException("no such log file: " + relativePath);
        }
        if (!Files.isReadable(candidate)) {
            throw new LogAccessException("log file is not readable: " + relativePath);
        }
        try {
            if (!candidate.toRealPath().startsWith(this.root.toRealPath())) {
                throw new LogAccessException("path escapes the configured log directory via a symbolic link: "
                        + relativePath);
            }
        } catch (IOException ex) {
            throw new LogAccessException("cannot resolve log file " + relativePath + ": " + ex.getMessage());
        }
        return candidate;
    }

    /**
     * @return the path relative to the log root, always using {@code /} as separator so
     * results look the same on Linux and Windows
     */
    public String relativize(Path path) {
        return this.root.relativize(path).toString().replace('\\', '/');
    }

}
