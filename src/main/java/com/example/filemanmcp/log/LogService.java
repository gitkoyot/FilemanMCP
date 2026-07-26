package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

/**
 * Read-only access to the configured log directory.
 *
 * <p>
 * Listing, reading and searching all stream their input, so memory use is bounded by the
 * requested result size rather than by file size, and {@code *.gz} files are decompressed
 * transparently (see {@link LogReaders}). Searching itself is delegated to a
 * {@link LogSearcher}: the system {@code grep}/{@code zgrep} binaries when they are present
 * and enabled, the built-in Java scanner otherwise.
 *
 * <p>
 * Every caller-supplied path goes through {@link LogPathResolver}; this class never touches
 * the file system with an unvalidated path.
 */
@Slf4j
@Service
public class LogService {

    /**
     * The REST path {@link LogController} streams files from. Embedded in download
     * responses so a client that hits the inline size limit is told where to go instead.
     */
    private static final String DOWNLOAD_PATH = "/api/logs/download";

    private final LogPathResolver resolver;

    private final LogsProperties properties;

    private final JavaLogSearcher javaSearcher;

    private final SystemGrepSearcher grepSearcher;

    private final List<PathMatcher> includeMatchers;

    // Not @RequiredArgsConstructor: the include globs are compiled once here rather than on
    // every listing, so this constructor does real work.
    public LogService(LogPathResolver resolver, LogsProperties properties, JavaLogSearcher javaSearcher,
                      SystemGrepSearcher grepSearcher) {
        this.resolver = resolver;
        this.properties = properties;
        this.javaSearcher = javaSearcher;
        this.grepSearcher = grepSearcher;
        this.includeMatchers = properties.getIncludeGlobs().stream().map(LogService::globMatcher).toList();
    }

    private static String downloadPath(String relative) {
        return DOWNLOAD_PATH + "?path=" + URLEncoder.encode(relative, StandardCharsets.UTF_8);
    }

    private static PathMatcher globMatcher(String pattern) {
        try {
            return FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        } catch (IllegalArgumentException | UnsupportedOperationException ex) {
            throw new LogAccessException("invalid glob pattern: " + pattern);
        }
    }

    private static int clamp(Integer value, int fallback, int min, int max) {
        int effective = (value == null) ? fallback : value;
        return Math.max(min, Math.min(max, effective));
    }

    /**
     * Lists files under the configured root, newest first.
     *
     * @param pattern   optional glob; without a {@code /} it is matched against the file
     *                  name ({@code *.log}), otherwise against the path relative to the root
     *                  ({@code nginx/*.log}). When absent, {@code fileman.logs.include-globs} applies.
     * @param recursive whether to descend into sub-directories
     * @param allFiles  when true, ignore {@code fileman.logs.include-globs} and list every
     *                  file, whatever its extension. An explicit {@code pattern} still applies.
     * @param limit     maximum number of files to return; clamped to
     *                  {@code fileman.logs.max-files}
     */
    public List<LogFileInfo> listFiles(String pattern, boolean recursive, boolean allFiles, Integer limit) {
        this.resolver.requireReadableRoot();
        int max = clamp(limit, this.properties.getMaxFiles(), 1, this.properties.getMaxFiles());
        PathMatcher matcher = optionalMatcher(pattern);
        try (Stream<Path> paths = Files.walk(this.resolver.root(), recursive ? Integer.MAX_VALUE : 1)) {
            return paths.filter(Files::isRegularFile)
                    .filter((path) -> matches(matcher, path, allFiles))
                    .map(this::describe)
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparingLong(LogFileInfo::lastModifiedEpochMillis).reversed())
                    .limit(max)
                    .toList();
        } catch (IOException ex) {
            throw new LogAccessException("failed to list " + this.resolver.root() + ": " + ex.getMessage());
        }
    }

    /**
     * Returns the last {@code lines} lines of a file — the usual starting point when
     * investigating a live service.
     *
     * @param path  path relative to the configured log root
     * @param lines number of trailing lines; clamped to {@code fileman.logs.max-lines}
     */
    public LogContent tail(String path, Integer lines) {
        Path file = this.resolver.resolve(path);
        int count = clamp(lines, 100, 1, this.properties.getMaxLines());
        Deque<String> buffer = new ArrayDeque<>();
        long totalLines = 0;
        try (BufferedReader reader = LogReaders.newReader(file)) {
            String line;
            while ((line = reader.readLine()) != null) {
                totalLines++;
                if (buffer.size() == count) {
                    buffer.removeFirst();
                }
                buffer.addLast(line);
            }
        } catch (IOException ex) {
            throw new LogAccessException("failed to read " + path + ": " + ex.getMessage());
        }
        long firstLine = buffer.isEmpty() ? 0 : totalLines - buffer.size() + 1;
        return new LogContent(this.resolver.relativize(file), firstLine, buffer.size(), firstLine > 1,
                List.copyOf(buffer));
    }

    /**
     * Returns a window of lines starting at {@code fromLine}, for paging through a file
     * once {@link #tail} or {@link #search} has located the interesting region.
     *
     * @param path     path relative to the configured log root
     * @param fromLine 1-based line number to start at; values below 1 are treated as 1
     * @param maxLines window size; clamped to {@code fileman.logs.max-lines}
     */
    public LogContent read(String path, Long fromLine, Integer maxLines) {
        Path file = this.resolver.resolve(path);
        long from = (fromLine == null || fromLine < 1) ? 1 : fromLine;
        int count = clamp(maxLines, 200, 1, this.properties.getMaxLines());
        List<String> lines = new ArrayList<>(Math.min(count, 1024));
        boolean hasMore = false;
        try (BufferedReader reader = LogReaders.newReader(file)) {
            String line;
            long lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber < from) {
                    continue;
                }
                if (lines.size() < count) {
                    lines.add(line);
                } else {
                    hasMore = true;
                    break;
                }
            }
        } catch (IOException ex) {
            throw new LogAccessException("failed to read " + path + ": " + ex.getMessage());
        }
        return new LogContent(this.resolver.relativize(file), lines.isEmpty() ? 0 : from, lines.size(), hasMore, lines);
    }

    /**
     * Reads a whole file and returns it base64-encoded, for a client that wants to save it.
     *
     * <p>
     * Unlike {@link #read}, this returns the file <em>verbatim</em>: a {@code *.gz} comes
     * back still compressed, so the caller ends up with a byte-identical copy.
     *
     * @param path path relative to the configured log root
     * @throws LogAccessException when the file exceeds
     *                            {@code fileman.logs.max-inline-download-bytes}
     */
    public FileDownload download(String path) {
        Path file = this.resolver.resolve(path);
        String relative = this.resolver.relativize(file);
        long size;
        try {
            size = Files.size(file);
        } catch (IOException ex) {
            throw new LogAccessException("failed to stat " + path + ": " + ex.getMessage());
        }
        long limit = this.properties.getMaxInlineDownloadBytes();
        if (size > limit) {
            throw new LogAccessException(relative + " is " + size + " bytes, over the " + limit
                    + " byte inline limit; stream it from " + downloadPath(relative) + " instead");
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            return new FileDownload(relative, size, Base64.getEncoder().encodeToString(bytes),
                    downloadPath(relative));
        } catch (IOException ex) {
            throw new LogAccessException("failed to read " + path + ": " + ex.getMessage());
        }
    }

    /**
     * Validates a caller-supplied path and hands back the real file, for the REST layer to
     * stream.
     *
     * <p>
     * This is the only method that lets a {@link Path} out of the service, and it exists
     * because streaming a large file to an HTTP response must not buffer it in memory
     * first. The path is fully validated before it is returned.
     *
     * @param path path relative to the configured log root
     */
    public Path fileForDownload(String path) {
        return this.resolver.resolve(path);
    }

    /**
     * Searches the log directory for lines matching a query.
     *
     * @param query        literal text, or a regular expression when {@code regex} is true
     * @param regex        whether to treat {@code query} as a regular expression; defaults to
     *                     false
     * @param ignoreCase   whether matching is case-insensitive; defaults to true, which is
     *                     what log investigation almost always wants
     * @param pattern      optional file glob, same semantics as in {@link #listFiles}
     * @param contextLines lines of context to return on each side of a match; clamped to
     *                     {@code fileman.logs.max-context-lines}
     * @param maxMatches   match limit; clamped to {@code fileman.logs.max-matches}
     */
    public LogSearchResult search(String query, Boolean regex, Boolean ignoreCase, String pattern, Integer contextLines,
                                  Integer maxMatches) {
        this.resolver.requireReadableRoot();
        if (query == null || query.isEmpty()) {
            throw new LogAccessException("query must not be empty");
        }
        boolean asRegex = Boolean.TRUE.equals(regex);
        // Compiled here purely to reject a broken expression before any file is opened, and
        // with the same message whichever engine ends up running.
        if (asRegex) {
            try {
                Pattern.compile(query);
            } catch (PatternSyntaxException ex) {
                throw new LogAccessException("invalid regular expression: " + ex.getDescription());
            }
        }
        SearchSpec spec = new SearchSpec(query, asRegex, ignoreCase == null || ignoreCase,
                clamp(contextLines, 0, 0, this.properties.getMaxContextLines()),
                clamp(maxMatches, 100, 1, this.properties.getMaxMatches()));

        PathMatcher matcher = optionalMatcher(pattern);
        List<Path> candidates;
        try (Stream<Path> paths = Files.walk(this.resolver.root())) {
            candidates = paths.filter(Files::isRegularFile)
                    .filter((path) -> matches(matcher, path, false))
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            throw new LogAccessException("failed to walk " + this.resolver.root() + ": " + ex.getMessage());
        }

        List<Path> searchable = new ArrayList<>(candidates.size());
        int skipped = 0;
        for (Path file : candidates) {
            if (withinSizeLimit(file)) {
                searchable.add(file);
            } else {
                skipped++;
            }
        }

        LogSearcher searcher = searcher();
        List<LogSearchMatch> matches = searcher.search(searchable, spec);
        return new LogSearchResult(query, asRegex, searcher.engine(), searchable.size(), skipped, matches.size(),
                matches.size() >= spec.maxMatches(), matches);
    }

    /**
     * @return the engine a search would use right now, {@code grep} or {@code java}. Part
     * of the server info a client fetches to understand why a search behaved as it did.
     */
    public String searchEngine() {
        return searcher().engine();
    }

    /**
     * grep when the host has it and it is not switched off, the Java scanner otherwise.
     */
    private LogSearcher searcher() {
        if (this.properties.isSystemGrepEnabled() && this.grepSearcher.available()) {
            return this.grepSearcher;
        }
        return this.javaSearcher;
    }

    private boolean withinSizeLimit(Path file) {
        try {
            return Files.size(file) <= this.properties.getMaxFileSizeBytes();
        } catch (IOException ex) {
            return false;
        }
    }

    private PathMatcher optionalMatcher(String pattern) {
        return (pattern == null || pattern.isBlank()) ? null : globMatcher(pattern);
    }

    private LogFileInfo describe(Path path) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            long modified = attributes.lastModifiedTime().toMillis();
            return new LogFileInfo(this.resolver.relativize(path), attributes.size(), modified,
                    Instant.ofEpochMilli(modified).toString());
        } catch (IOException | UncheckedIOException ex) {
            log.debug("skipping unreadable entry {}: {}", path, ex.getMessage());
            return null;
        }
    }

    /**
     * A pattern without a separator is matched against the file name, which is what
     * {@code *.log} intuitively means; anything else is matched against the relative path.
     *
     * <p>
     * With no pattern at all the configured include globs decide, unless {@code allFiles}
     * waives them.
     */
    private boolean matches(PathMatcher matcher, Path path, boolean allFiles) {
        Path relative = Path.of(this.resolver.relativize(path));
        if (matcher != null) {
            return matcher.matches(relative) || matcher.matches(relative.getFileName());
        }
        if (allFiles) {
            return true;
        }
        return this.includeMatchers.stream()
                .anyMatch((include) -> include.matches(relative) || include.matches(relative.getFileName()));
    }

}
