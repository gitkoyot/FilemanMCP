package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Behaviour of {@link LogService} with the built-in Java search engine.
 *
 * <p>
 * {@code system-grep-enabled} is switched off deliberately: these tests pin the semantics
 * of the portable engine, which must hold on every host including Windows. The grep engine
 * is covered separately by {@link SystemGrepSearcherTest}, which skips itself when the
 * binary is absent.
 */
class LogServiceTest {

    @TempDir
    Path root;

    private LogsProperties properties;

    private LogService service;

    private static String numberedLines(int count) {
        return IntStream.rangeClosed(1, count).mapToObj((i) -> "line " + i).reduce("", (a, b) -> a + b + "\n");
    }

    @BeforeEach
    void setUp() {
        this.properties = new LogsProperties();
        this.properties.setDirectory(this.root);
        this.properties.setSystemGrepEnabled(false);
        LogPathResolver resolver = new LogPathResolver(this.properties);
        this.service = new LogService(resolver, this.properties, new JavaLogSearcher(resolver),
                new SystemGrepSearcher(resolver, this.properties), new LogLineSummarizer(resolver));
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
    void listsOnlyFilesMatchingIncludeGlobs() throws IOException {
        write("app.log", "a\n");
        write("notes.md", "b\n");

        assertThat(this.service.listFiles(null, true, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("app.log");
    }

    @Test
    void allFilesIgnoresIncludeGlobs() throws IOException {
        write("app.log", "a\n");
        write("notes.md", "b\n");
        write("application.conf", "c\n");

        assertThat(this.service.listFiles(null, true, true, null, null, null)).extracting(LogFileInfo::path)
                .containsExactlyInAnyOrder("app.log", "notes.md", "application.conf");
    }

    @Test
    void explicitPatternWinsOverAllFilesFlag() throws IOException {
        write("app.log", "a\n");
        write("notes.md", "b\n");

        assertThat(this.service.listFiles("*.md", true, true, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("notes.md");
    }

    @Test
    void listsRecursivelyAndReportsPathsWithForwardSlashes() throws IOException {
        write("nginx/error.log", "a\n");

        assertThat(this.service.listFiles(null, true, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void nonRecursiveListingSkipsSubdirectories() throws IOException {
        write("app.log", "a\n");
        write("nginx/error.log", "b\n");

        assertThat(this.service.listFiles(null, false, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("app.log");
    }

    @Test
    void patternWithoutSlashMatchesFileName() throws IOException {
        write("nginx/error.log", "a\n");
        write("nginx/access.log", "b\n");

        assertThat(this.service.listFiles("error*", true, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void patternWithSlashMatchesRelativePath() throws IOException {
        write("nginx/error.log", "a\n");
        write("app/error.log", "b\n");

        assertThat(this.service.listFiles("nginx/*.log", true, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void listingIsNewestFirst() throws IOException {
        Path older = write("old.log", "a\n");
        Path newer = write("new.log", "b\n");
        Files.setLastModifiedTime(older, java.nio.file.attribute.FileTime.fromMillis(1_000_000L));
        Files.setLastModifiedTime(newer, java.nio.file.attribute.FileTime.fromMillis(2_000_000L));

        assertThat(this.service.listFiles(null, true, false, null, null, null)).extracting(LogFileInfo::path)
                .containsExactly("new.log", "old.log");
    }

    @Test
    void tailReturnsTrailingLinesWithCorrectNumbering() throws IOException {
        write("app.log", numberedLines(10));

        LogContent content = this.service.tail("app.log", 3);

        assertThat(content.lines()).containsExactly("line 8", "line 9", "line 10");
        assertThat(content.firstLine()).isEqualTo(8);
        assertThat(content.lineCount()).isEqualTo(3);
        assertThat(content.hasMore()).isTrue();
    }

    @Test
    void tailOfShortFileReportsNoMore() throws IOException {
        write("app.log", numberedLines(2));

        LogContent content = this.service.tail("app.log", 100);

        assertThat(content.lines()).containsExactly("line 1", "line 2");
        assertThat(content.firstLine()).isEqualTo(1);
        assertThat(content.hasMore()).isFalse();
    }

    @Test
    void tailOfEmptyFileReturnsNothing() throws IOException {
        write("app.log", "");

        LogContent content = this.service.tail("app.log", 10);

        assertThat(content.lines()).isEmpty();
        assertThat(content.firstLine()).isZero();
        assertThat(content.hasMore()).isFalse();
    }

    @Test
    void tailIsClampedToConfiguredMaximum() throws IOException {
        this.properties.setMaxLines(2);
        write("app.log", numberedLines(10));

        assertThat(this.service.tail("app.log", 500).lines()).containsExactly("line 9", "line 10");
    }

    @Test
    void readReturnsWindowAndSignalsMore() throws IOException {
        write("app.log", numberedLines(10));

        LogContent content = this.service.read("app.log", 4L, 3);

        assertThat(content.lines()).containsExactly("line 4", "line 5", "line 6");
        assertThat(content.firstLine()).isEqualTo(4);
        assertThat(content.hasMore()).isTrue();
    }

    @Test
    void readToEndOfFileSignalsNoMore() throws IOException {
        write("app.log", numberedLines(5));

        assertThat(this.service.read("app.log", 4L, 10).hasMore()).isFalse();
    }

    @Test
    void readBeyondEndOfFileReturnsNothing() throws IOException {
        write("app.log", numberedLines(3));

        LogContent content = this.service.read("app.log", 99L, 10);

        assertThat(content.lines()).isEmpty();
        assertThat(content.firstLine()).isZero();
    }

    @Test
    void gzipFilesAreReadDecompressed() throws IOException {
        writeGzip("app.log.1.gz", numberedLines(5));

        assertThat(this.service.read("app.log.1.gz", 1L, 10).lines()).containsExactly("line 1", "line 2", "line 3",
                "line 4", "line 5");
        assertThat(this.service.tail("app.log.1.gz", 2).lines()).containsExactly("line 4", "line 5");
    }

    @Test
    void gzipFilesAreSearched() throws IOException {
        writeGzip("app.log.1.gz", "nothing\nOutOfMemoryError in rotated log\n");

        LogSearchResult result = this.service.search("outofmemoryerror", false, null, null, null, 0, 10);

        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.matches().get(0).path()).isEqualTo("app.log.1.gz");
        assertThat(result.matches().get(0).lineNumber()).isEqualTo(2);
    }

    @Test
    void searchIsCaseInsensitiveByDefault() throws IOException {
        write("app.log", "nothing\nOutOfMemoryError here\n");

        LogSearchResult result = this.service.search("outofmemoryerror", false, null, null, null, 0, 10);

        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.matches().get(0).lineNumber()).isEqualTo(2);
        assertThat(result.matches().get(0).path()).isEqualTo("app.log");
    }

    @Test
    void searchReportsWhichEngineRan() throws IOException {
        write("app.log", "boom\n");

        assertThat(this.service.search("boom", false, null, null, null, 0, 10).engine()).isEqualTo("java");
    }

    @Test
    void searchCanBeCaseSensitive() throws IOException {
        write("app.log", "OutOfMemoryError\n");

        assertThat(this.service.search("outofmemoryerror", false, false, null, null, 0, 10).matchCount()).isZero();
    }

    @Test
    void literalQueryDoesNotBehaveLikeRegex() throws IOException {
        write("app.log", "a.c\nabc\n");

        LogSearchResult result = this.service.search("a.c", false, null, null, null, 0, 10);

        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.matches().get(0).line()).isEqualTo("a.c");
    }

    @Test
    void regexQueryMatchesPattern() throws IOException {
        write("app.log", "ERROR connect timeout\nINFO ok\n");

        assertThat(this.service.search("ERROR.*timeout", true, null, null, null, 0, 10).matchCount()).isEqualTo(1);
    }

    @Test
    void invalidRegexIsReportedAsCallerError() throws IOException {
        write("app.log", "x\n");

        assertThatThrownBy(() -> this.service.search("[unclosed", true, null, null, null, 0, 10))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("invalid regular expression");
    }

    @Test
    void searchReturnsSurroundingContext() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line 5", false, null, null, null, 2, 10);

        assertThat(result.matches()).hasSize(1);
        assertThat(result.matches().get(0).before()).containsExactly("line 3", "line 4");
        assertThat(result.matches().get(0).after()).containsExactly("line 6", "line 7");
    }

    @Test
    void contextIsTruncatedAtFileBoundaries() throws IOException {
        write("app.log", numberedLines(3));

        LogSearchResult result = this.service.search("line 3", false, null, null, null, 5, 10);

        assertThat(result.matches().get(0).before()).containsExactly("line 1", "line 2");
        assertThat(result.matches().get(0).after()).isEmpty();
    }

    @Test
    void searchStopsAtMatchLimitAndFlagsTruncation() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line", false, null, null, null, 0, 3);

        assertThat(result.matchCount()).isEqualTo(3);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void searchKeepsMatchesInLineOrderWithContext() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line", false, null, null, null, 1, 10);

        assertThat(result.matches()).extracting((match) -> match.lineNumber())
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
    }

    @Test
    void searchHonoursFilePattern() throws IOException {
        write("app.log", "boom\n");
        write("other.log", "boom\n");

        LogSearchResult result = this.service.search("boom", false, null, "app.log", null, 0, 10);

        assertThat(result.filesScanned()).isEqualTo(1);
        assertThat(result.matches()).extracting((match) -> match.path()).containsExactly("app.log");
    }

    @Test
    void searchSkipsFilesOverTheSizeLimit() throws IOException {
        this.properties.setMaxFileSizeBytes(4);
        write("app.log", "boom boom boom\n");

        LogSearchResult result = this.service.search("boom", false, null, null, null, 0, 10);

        assertThat(result.filesScanned()).isZero();
        assertThat(result.filesSkipped()).isEqualTo(1);
        assertThat(result.matchCount()).isZero();
    }

    @Test
    void emptyQueryIsRejected() {
        assertThatThrownBy(() -> this.service.search("", false, null, null, null, 0, 10))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("must not be empty");
    }

    @Test
    void malformedBytesDoNotFailTheRead() throws IOException {
        Files.write(this.root.resolve("app.log"), new byte[]{'o', 'k', (byte) 0xC3, (byte) 0x28, '\n'});

        List<String> lines = this.service.tail("app.log", 10).lines();

        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).startsWith("ok");
    }

    @Test
    void downloadReturnsExactBytesBase64Encoded() throws IOException {
        write("app.log", "hello\n");

        FileDownload download = this.service.download("app.log");

        assertThat(download.path()).isEqualTo("app.log");
        assertThat(download.sizeBytes()).isEqualTo(6);
        assertThat(Base64.getDecoder().decode(download.contentBase64())).isEqualTo("hello\n".getBytes(
                StandardCharsets.UTF_8));
        assertThat(download.downloadPath()).isEqualTo("/api/logs/download?path=app.log");
    }

    @Test
    void downloadReturnsGzipFileStillCompressed() throws IOException {
        Path file = writeGzip("app.log.1.gz", "line 1\n");

        FileDownload download = this.service.download("app.log.1.gz");

        assertThat(Base64.getDecoder().decode(download.contentBase64())).isEqualTo(Files.readAllBytes(file));
    }

    @Test
    void downloadUrlEncodesPathsWithSubdirectories() throws IOException {
        write("nginx/error.log", "x\n");

        assertThat(this.service.download("nginx/error.log").downloadPath())
                .isEqualTo("/api/logs/download?path=nginx%2Ferror.log");
    }

    @Test
    void downloadRejectsFilesOverTheInlineLimitAndNamesTheAlternative() throws IOException {
        this.properties.setMaxInlineDownloadBytes(3);
        write("app.log", "far too long\n");

        assertThatThrownBy(() -> this.service.download("app.log")).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("inline limit")
                .hasMessageContaining("/api/logs/download?path=app.log");
    }

    @Test
    void downloadRejectsPathsOutsideTheRoot() {
        assertThatThrownBy(() -> this.service.download("../secret.txt")).isInstanceOf(LogAccessException.class);
    }

    @Test
    void fileForDownloadValidatesBeforeReturningThePath() throws IOException {
        Path file = write("app.log", "x\n");

        assertThat(this.service.fileForDownload("app.log")).isEqualTo(file.toAbsolutePath().normalize());
        assertThatThrownBy(() -> this.service.fileForDownload("../secret.txt"))
                .isInstanceOf(LogAccessException.class);
    }

    @Test
    void searchEngineReportsTheJavaScannerWhenGrepIsDisabled() {
        assertThat(this.service.searchEngine()).isEqualTo("java");
    }

    @Test
    void listingCanBeLimitedToRecentlyModifiedFiles() throws IOException {
        Path stale = write("old.log", "a\n");
        write("fresh.log", "b\n");
        Files.setLastModifiedTime(stale, FileTime.from(Instant.now().minus(Duration.ofDays(2))));

        assertThat(this.service.listFiles(null, true, false, "1h", null, null)).extracting(LogFileInfo::path)
                .containsExactly("fresh.log");
    }

    @Test
    void listingAcceptsAnAbsoluteInstantAsTheLowerBound() throws IOException {
        Path stale = write("old.log", "a\n");
        write("fresh.log", "b\n");
        Files.setLastModifiedTime(stale, FileTime.fromMillis(1_000_000L));

        assertThat(this.service.listFiles(null, true, false, "2000-01-01T00:00:00Z", null, null))
                .extracting(LogFileInfo::path)
                .containsExactly("fresh.log");
    }

    @Test
    void listingRejectsAnUnparseableLowerBound() throws IOException {
        write("app.log", "a\n");

        assertThatThrownBy(() -> this.service.listFiles(null, true, false, "yesterday", null, null))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("cannot understand the time");
    }

    @Test
    void listingCanBeSortedBySizeAndName() throws IOException {
        write("small.log", "a\n");
        write("big.log", numberedLines(50));

        assertThat(this.service.listFiles(null, true, false, null, LogFileSortField.SIZE, null))
                .extracting(LogFileInfo::path)
                .containsExactly("big.log", "small.log");
        assertThat(this.service.listFiles(null, true, false, null, LogFileSortField.NAME, null))
                .extracting(LogFileInfo::path)
                .containsExactly("big.log", "small.log");
    }

    @Test
    void searchCanBeLimitedToRecentlyModifiedFiles() throws IOException {
        Path stale = write("old.log", "boom\n");
        write("fresh.log", "boom\n");
        Files.setLastModifiedTime(stale, FileTime.from(Instant.now().minus(Duration.ofDays(2))));

        LogSearchResult result = this.service.search("boom", false, null, null, "1h", 0, 10);

        assertThat(result.filesScanned()).isEqualTo(1);
        assertThat(result.matches()).extracting(LogSearchMatch::path).containsExactly("fresh.log");
    }

    @Test
    void summaryGroupsLinesDifferingOnlyInTimestampsAndNumbers() throws IOException {
        write("app.log", """
                2026-07-26 09:14:02,113 ERROR order 4711 failed after 350ms
                2026-07-26 09:14:07,882 ERROR order 4712 failed after 12ms
                2026-07-26 09:15:01,004 ERROR order 4713 failed after 8ms
                2026-07-26 09:15:02,004 INFO started fine
                """);

        LogSummary summary = this.service.summarize("ERROR", false, null, null, null, 10);

        assertThat(summary.patterns()).hasSize(1);
        LogPattern pattern = summary.patterns().get(0);
        assertThat(pattern.count()).isEqualTo(3);
        assertThat(pattern.pattern()).isEqualTo("<TS> ERROR order <N> failed after <N>ms");
        assertThat(pattern.firstLine()).isEqualTo(1);
        assertThat(pattern.lastLine()).isEqualTo(3);
        assertThat(pattern.firstTimestamp()).isEqualTo("2026-07-26 09:14:02,113");
        assertThat(pattern.lastTimestamp()).isEqualTo("2026-07-26 09:15:01,004");
        assertThat(pattern.example()).isEqualTo("2026-07-26 09:14:02,113 ERROR order 4711 failed after 350ms");
        assertThat(summary.matchedLines()).isEqualTo(3);
        assertThat(summary.linesScanned()).isEqualTo(4);
        assertThat(summary.filter()).isEqualTo("ERROR");
        assertThat(summary.truncated()).isFalse();
    }

    @Test
    void summaryWithoutFilterCountsEveryLine() throws IOException {
        write("app.log", "alpha\nbeta\nalpha\n");

        LogSummary summary = this.service.summarize(null, false, null, null, null, 10);

        assertThat(summary.linesScanned()).isEqualTo(3);
        assertThat(summary.matchedLines()).isEqualTo(3);
        assertThat(summary.distinctPatterns()).isEqualTo(2);
        assertThat(summary.patterns()).extracting(LogPattern::count).containsExactly(2L, 1L);
    }

    @Test
    void summaryOrdersPatternsByFrequencyAndHonoursMaxPatterns() throws IOException {
        write("app.log", "rare thing\ncommon thing\ncommon thing\ncommon thing\nmiddling\nmiddling\n");

        LogSummary summary = this.service.summarize(null, false, null, null, null, 2);

        assertThat(summary.patterns()).extracting(LogPattern::pattern)
                .containsExactly("common thing", "middling");
        assertThat(summary.distinctPatterns()).isEqualTo(3);
    }

    @Test
    void summaryFlagsTruncationWhenTooManyDistinctPatterns() throws IOException {
        this.properties.setMaxDistinctPatterns(1);
        write("app.log", "alpha\nbeta\ngamma\n");

        LogSummary summary = this.service.summarize(null, false, null, null, null, 10);

        assertThat(summary.truncated()).isTrue();
        assertThat(summary.distinctPatterns()).isEqualTo(1);
        // Everything is still counted, so the totals do not lie about what was read.
        assertThat(summary.matchedLines()).isEqualTo(3);
    }

    @Test
    void summarySpansFilesAndReportsWhereAPatternWasLastSeen() throws IOException {
        write("a.log", "boom happened\n");
        write("b.log", "filler\nboom happened\n");

        LogSummary summary = this.service.summarize("boom", false, null, null, null, 10);

        LogPattern pattern = summary.patterns().get(0);
        assertThat(pattern.count()).isEqualTo(2);
        assertThat(pattern.firstPath()).isEqualTo("a.log");
        assertThat(pattern.lastPath()).isEqualTo("b.log");
        assertThat(pattern.lastLine()).isEqualTo(2);
        assertThat(summary.filesScanned()).isEqualTo(2);
    }

    @Test
    void summaryReadsGzipFiles() throws IOException {
        writeGzip("app.log.1.gz", "boom\nboom\n");

        assertThat(this.service.summarize("boom", false, null, null, null, 10).matchedLines()).isEqualTo(2);
    }

    @Test
    void summaryRejectsAnInvalidRegexFilter() throws IOException {
        write("app.log", "x\n");

        assertThatThrownBy(() -> this.service.summarize("[unclosed", true, null, null, null, 10))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("invalid regular expression");
    }

    @Test
    void summaryIsClampedToConfiguredMaxPatterns() throws IOException {
        this.properties.setMaxPatterns(1);
        write("app.log", "alpha\nbeta\n");

        assertThat(this.service.summarize(null, false, null, null, null, 500).patterns()).hasSize(1);
    }

}
