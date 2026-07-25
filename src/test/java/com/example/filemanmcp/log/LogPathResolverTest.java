package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The security-relevant unit in this project: everything the server reads is gated by
 * {@link LogPathResolver}, so its rejection rules are tested directly rather than through
 * the service.
 */
class LogPathResolverTest {

    @TempDir
    Path root;

    @TempDir
    Path outside;

    private LogPathResolver resolver;

    @BeforeEach
    void setUp() {
        LogsProperties properties = new LogsProperties();
        properties.setDirectory(this.root);
        this.resolver = new LogPathResolver(properties);
    }

    @Test
    void resolvesFileInsideRoot() throws IOException {
        Path file = Files.writeString(this.root.resolve("app.log"), "hello\n");

        assertThat(this.resolver.resolve("app.log")).isEqualTo(file.toAbsolutePath().normalize());
    }

    @Test
    void resolvesFileInSubdirectory() throws IOException {
        Files.createDirectories(this.root.resolve("nginx"));
        Files.writeString(this.root.resolve("nginx/error.log"), "boom\n");

        assertThat(this.resolver.relativize(this.resolver.resolve("nginx/error.log"))).isEqualTo("nginx/error.log");
    }

    @Test
    void rejectsTraversalOutsideRoot() throws IOException {
        Files.writeString(this.outside.resolve("secret.txt"), "secret\n");
        String traversal = "../" + this.outside.getFileName() + "/secret.txt";

        assertThatThrownBy(() -> this.resolver.resolve(traversal)).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("escapes");
    }

    @Test
    void rejectsAbsolutePathOutsideRoot() throws IOException {
        Path secret = Files.writeString(this.outside.resolve("secret.txt"), "secret\n");

        assertThatThrownBy(() -> this.resolver.resolve(secret.toAbsolutePath().toString()))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("escapes");
    }

    @Test
    void rejectsBlankPath() {
        assertThatThrownBy(() -> this.resolver.resolve("  ")).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("blank");
    }

    @Test
    void rejectsMissingFile() {
        assertThatThrownBy(() -> this.resolver.resolve("nope.log")).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("no such log file");
    }

    @Test
    void rejectsDirectory() throws IOException {
        Files.createDirectories(this.root.resolve("nginx"));

        assertThatThrownBy(() -> this.resolver.resolve("nginx")).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("no such log file");
    }

    @Test
    void requireReadableRootFailsWhenDirectoryMissing() {
        LogsProperties properties = new LogsProperties();
        properties.setDirectory(this.root.resolve("does-not-exist"));
        LogPathResolver missing = new LogPathResolver(properties);

        assertThatThrownBy(missing::requireReadableRoot).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("does not exist");
    }

}
