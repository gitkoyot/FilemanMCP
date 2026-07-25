package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.LogContent;
import com.example.filemanmcp.log.model.LogFileInfo;
import com.example.filemanmcp.log.model.LogSearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        this.service = new LogService(new LogPathResolver(this.properties), this.properties);
    }

    private Path write(String relative, String content) throws IOException {
        Path file = this.root.resolve(relative);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    @Test
    void listsOnlyFilesMatchingIncludeGlobs() throws IOException {
        write("app.log", "a\n");
        write("notes.md", "b\n");

        assertThat(this.service.listFiles(null, true, null)).extracting(LogFileInfo::path).containsExactly("app.log");
    }

    @Test
    void listsRecursivelyAndReportsPathsWithForwardSlashes() throws IOException {
        write("nginx/error.log", "a\n");

        assertThat(this.service.listFiles(null, true, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void nonRecursiveListingSkipsSubdirectories() throws IOException {
        write("app.log", "a\n");
        write("nginx/error.log", "b\n");

        assertThat(this.service.listFiles(null, false, null)).extracting(LogFileInfo::path).containsExactly("app.log");
    }

    @Test
    void patternWithoutSlashMatchesFileName() throws IOException {
        write("nginx/error.log", "a\n");
        write("nginx/access.log", "b\n");

        assertThat(this.service.listFiles("error*", true, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void patternWithSlashMatchesRelativePath() throws IOException {
        write("nginx/error.log", "a\n");
        write("app/error.log", "b\n");

        assertThat(this.service.listFiles("nginx/*.log", true, null)).extracting(LogFileInfo::path)
                .containsExactly("nginx/error.log");
    }

    @Test
    void listingIsNewestFirst() throws IOException {
        Path older = write("old.log", "a\n");
        Path newer = write("new.log", "b\n");
        Files.setLastModifiedTime(older, java.nio.file.attribute.FileTime.fromMillis(1_000_000L));
        Files.setLastModifiedTime(newer, java.nio.file.attribute.FileTime.fromMillis(2_000_000L));

        assertThat(this.service.listFiles(null, true, null)).extracting(LogFileInfo::path)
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
    void searchIsCaseInsensitiveByDefault() throws IOException {
        write("app.log", "nothing\nOutOfMemoryError here\n");

        LogSearchResult result = this.service.search("outofmemoryerror", false, null, null, 0, 10);

        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.matches().get(0).lineNumber()).isEqualTo(2);
        assertThat(result.matches().get(0).path()).isEqualTo("app.log");
    }

    @Test
    void searchCanBeCaseSensitive() throws IOException {
        write("app.log", "OutOfMemoryError\n");

        assertThat(this.service.search("outofmemoryerror", false, false, null, 0, 10).matchCount()).isZero();
    }

    @Test
    void literalQueryDoesNotBehaveLikeRegex() throws IOException {
        write("app.log", "a.c\nabc\n");

        LogSearchResult result = this.service.search("a.c", false, null, null, 0, 10);

        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.matches().get(0).line()).isEqualTo("a.c");
    }

    @Test
    void regexQueryMatchesPattern() throws IOException {
        write("app.log", "ERROR connect timeout\nINFO ok\n");

        assertThat(this.service.search("ERROR.*timeout", true, null, null, 0, 10).matchCount()).isEqualTo(1);
    }

    @Test
    void invalidRegexIsReportedAsCallerError() throws IOException {
        write("app.log", "x\n");

        assertThatThrownBy(() -> this.service.search("[unclosed", true, null, null, 0, 10))
                .isInstanceOf(LogAccessException.class)
                .hasMessageContaining("invalid regular expression");
    }

    @Test
    void searchReturnsSurroundingContext() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line 5", false, null, null, 2, 10);

        assertThat(result.matches()).hasSize(1);
        assertThat(result.matches().get(0).before()).containsExactly("line 3", "line 4");
        assertThat(result.matches().get(0).after()).containsExactly("line 6", "line 7");
    }

    @Test
    void contextIsTruncatedAtFileBoundaries() throws IOException {
        write("app.log", numberedLines(3));

        LogSearchResult result = this.service.search("line 3", false, null, null, 5, 10);

        assertThat(result.matches().get(0).before()).containsExactly("line 1", "line 2");
        assertThat(result.matches().get(0).after()).isEmpty();
    }

    @Test
    void searchStopsAtMatchLimitAndFlagsTruncation() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line", false, null, null, 0, 3);

        assertThat(result.matchCount()).isEqualTo(3);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void searchKeepsMatchesInLineOrderWithContext() throws IOException {
        write("app.log", numberedLines(10));

        LogSearchResult result = this.service.search("line", false, null, null, 1, 10);

        assertThat(result.matches()).extracting((match) -> match.lineNumber())
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
    }

    @Test
    void searchHonoursFilePattern() throws IOException {
        write("app.log", "boom\n");
        write("other.log", "boom\n");

        LogSearchResult result = this.service.search("boom", false, null, "app.log", 0, 10);

        assertThat(result.filesScanned()).isEqualTo(1);
        assertThat(result.matches()).extracting((match) -> match.path()).containsExactly("app.log");
    }

    @Test
    void searchSkipsFilesOverTheSizeLimit() throws IOException {
        this.properties.setMaxFileSizeBytes(4);
        write("app.log", "boom boom boom\n");

        LogSearchResult result = this.service.search("boom", false, null, null, 0, 10);

        assertThat(result.filesScanned()).isZero();
        assertThat(result.filesSkipped()).isEqualTo(1);
        assertThat(result.matchCount()).isZero();
    }

    @Test
    void emptyQueryIsRejected() {
        assertThatThrownBy(() -> this.service.search("", false, null, null, 0, 10))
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

}
