package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.LogSearchMatch;
import com.example.filemanmcp.log.model.LogSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Behaviour of the {@code grep}-backed search engine.
 *
 * <p>
 * Every test starts by assuming the binary exists, so the whole class skips on hosts
 * without it — Windows developer machines, minimal containers — instead of failing. That is
 * also the honest test of the fallback: if these skip, {@link LogServiceTest} still pins the
 * behaviour that host will actually get.
 *
 * <p>
 * The parity tests matter most. Two engines that disagree would make results depend on
 * which host answered, so the interesting cases are checked against
 * {@link JavaLogSearcher} rather than against hand-written expectations.
 */
class SystemGrepSearcherTest {

    @TempDir
    Path root;

    private LogsProperties properties;

    private LogPathResolver resolver;

    private SystemGrepSearcher grepSearcher;

    private JavaLogSearcher javaSearcher;

    private static boolean commandExists(String command) {
        try {
            Process process = new ProcessBuilder(command, "--version").redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException ex) {
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String numberedLines(int count) {
        return IntStream.rangeClosed(1, count).mapToObj((i) -> "line " + i).reduce("", (a, b) -> a + b + "\n");
    }

    @BeforeEach
    void setUp() {
        this.properties = new LogsProperties();
        this.properties.setDirectory(this.root);
        this.resolver = new LogPathResolver(this.properties);
        this.grepSearcher = new SystemGrepSearcher(this.resolver, this.properties);
        this.javaSearcher = new JavaLogSearcher(this.resolver);
        assumeTrue(this.grepSearcher.available(), "system grep is not available on this host");
    }

    private Path write(String relative, String content) throws IOException {
        Path file = this.root.resolve(relative);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private Path writeGzip(String relative, String content) throws IOException {
        Path file = this.root.resolve(relative);
        Files.createDirectories(file.getParent());
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    @Test
    void findsLiteralMatchWithLineNumberAndRelativePath() throws IOException {
        Path file = write("app.log", "nothing\nOutOfMemoryError here\n");

        List<LogSearchMatch> matches = this.grepSearcher.search(List.of(file),
                new SearchSpec("OutOfMemoryError", false, false, 0, 10));

        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).path()).isEqualTo("app.log");
        assertThat(matches.get(0).lineNumber()).isEqualTo(2);
        assertThat(matches.get(0).line()).isEqualTo("OutOfMemoryError here");
    }

    @Test
    void treatsLiteralQueryAsFixedString() throws IOException {
        Path file = write("app.log", "a.c\nabc\n");

        List<LogSearchMatch> matches = this.grepSearcher.search(List.of(file),
                new SearchSpec("a.c", false, false, 0, 10));

        assertThat(matches).extracting(LogSearchMatch::line).containsExactly("a.c");
    }

    @Test
    void honoursIgnoreCase() throws IOException {
        Path file = write("app.log", "OutOfMemoryError\n");

        assertThat(this.grepSearcher.search(List.of(file), new SearchSpec("outofmemoryerror", false, true, 0, 10)))
                .hasSize(1);
        assertThat(this.grepSearcher.search(List.of(file), new SearchSpec("outofmemoryerror", false, false, 0, 10)))
                .isEmpty();
    }

    @Test
    void supportsRegularExpressions() throws IOException {
        Path file = write("app.log", "ERROR connect timeout\nINFO ok\n");

        assertThat(this.grepSearcher.search(List.of(file), new SearchSpec("ERROR.*timeout", true, false, 0, 10)))
                .hasSize(1);
    }

    @Test
    void capsMatchesAtTheRequestedLimit() throws IOException {
        Path file = write("app.log", numberedLines(10));

        assertThat(this.grepSearcher.search(List.of(file), new SearchSpec("line", false, false, 0, 3))).hasSize(3);
    }

    @Test
    void searchesGzipFilesWithZgrep() throws IOException {
        assumeTrue(commandExists(this.properties.getZgrepCommand()), "zgrep is not available on this host");
        Path file = writeGzip("app.log.1.gz", "nothing\nOutOfMemoryError in rotated log\n");

        List<LogSearchMatch> matches = this.grepSearcher.search(List.of(file),
                new SearchSpec("OutOfMemoryError", false, false, 0, 10));

        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).path()).isEqualTo("app.log.1.gz");
        assertThat(matches.get(0).lineNumber()).isEqualTo(2);
    }

    @Test
    void aQueryThatLooksLikeAShellCommandIsJustText() throws IOException {
        // No shell is involved, so this must be searched for literally, not executed.
        Path file = write("app.log", "harmless\nvalue=; touch pwned\n");
        Path marker = this.root.resolve("pwned");

        List<LogSearchMatch> matches = this.grepSearcher.search(List.of(file),
                new SearchSpec("; touch pwned", false, false, 0, 10));

        assertThat(matches).hasSize(1);
        assertThat(Files.exists(marker)).isFalse();
    }

    @Test
    void aQueryStartingWithADashIsNotTakenAsAnOption() throws IOException {
        Path file = write("app.log", "ok\n--version here\n");

        List<LogSearchMatch> matches = this.grepSearcher.search(List.of(file),
                new SearchSpec("--version", false, false, 0, 10));

        assertThat(matches).extracting(LogSearchMatch::line).containsExactly("--version here");
    }

    @Test
    void matchesTheJavaEngineOnAnIsolatedMatchWithContext() throws IOException {
        Path file = write("app.log", numberedLines(10));
        SearchSpec spec = new SearchSpec("line 5", false, false, 2, 10);

        assertThat(this.grepSearcher.search(List.of(file), spec))
                .isEqualTo(this.javaSearcher.search(List.of(file), spec));
    }

    @Test
    void matchesTheJavaEngineOnAdjacentMatchesWithOverlappingContext() throws IOException {
        Path file = write("app.log", numberedLines(10));
        SearchSpec spec = new SearchSpec("line", false, false, 1, 10);

        assertThat(this.grepSearcher.search(List.of(file), spec))
                .isEqualTo(this.javaSearcher.search(List.of(file), spec));
    }

    @Test
    void matchesTheJavaEngineOnMatchesSeparatedByAGap() throws IOException {
        Path file = write("app.log", "hit\nfiller\nfiller\nfiller\nfiller\nfiller\nhit\n");
        SearchSpec spec = new SearchSpec("hit", false, false, 1, 10);

        assertThat(this.grepSearcher.search(List.of(file), spec))
                .isEqualTo(this.javaSearcher.search(List.of(file), spec));
    }

    @Test
    void matchesTheJavaEngineAtFileBoundaries() throws IOException {
        Path file = write("app.log", numberedLines(3));
        SearchSpec spec = new SearchSpec("line 3", false, false, 5, 10);

        assertThat(this.grepSearcher.search(List.of(file), spec))
                .isEqualTo(this.javaSearcher.search(List.of(file), spec));
    }

    @Test
    void logServiceReportsGrepAsTheActiveEngine() throws IOException {
        write("app.log", "boom\n");
        LogService service = new LogService(this.resolver, this.properties, this.javaSearcher, this.grepSearcher,
                new LogLineSummarizer(this.resolver));

        LogSearchResult result = service.search("boom", false, null, null, null, 0, 10);

        assertThat(service.searchEngine()).isEqualTo("grep");
        assertThat(result.engine()).isEqualTo("grep");
        assertThat(result.matchCount()).isEqualTo(1);
    }

    @Test
    void disablingSystemGrepFallsBackToTheJavaEngine() throws IOException {
        write("app.log", "boom\n");
        this.properties.setSystemGrepEnabled(false);
        LogService service = new LogService(this.resolver, this.properties, this.javaSearcher, this.grepSearcher,
                new LogLineSummarizer(this.resolver));

        assertThat(service.search("boom", false, null, null, null, 0, 10).engine()).isEqualTo("java");
    }

}
