package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * REST mirror of the log MCP tools, so the same functionality can be exercised with curl
 * or Swagger UI without an MCP client. It delegates to {@link LogService} and adds no
 * behaviour of its own.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/logs")
@Tag(name = "Logs", description = "Read-only access to the configured log directory. Mirrors the MCP log tools.")
public class LogController {

    private final LogService logService;

    @GetMapping("/files")
    @Operation(summary = "List files",
            description = """
                    Lists files under the configured log directory, newest first. By default only files \
                    matching `fileman.logs.include-globs` are returned; pass `allFiles=true` for everything. \
                    Equivalent to the `list_log_files` MCP tool.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Files listed, newest first."),
            @ApiResponse(responseCode = "400",
                    description = "Invalid glob, or the configured log directory is unreadable.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public List<LogFileInfo> listFiles(
            @Parameter(description = """
                    Optional file glob. Without a slash it filters on the file name (`*.log`); with a slash \
                    it filters on the path relative to the log root (`nginx/*.log`). Omit to use the \
                    configured `fileman.logs.include-globs`.""",
                    example = "*.log") @RequestParam(required = false) String pattern,

            @Parameter(description = "Descend into sub-directories.",
                    example = "true") @RequestParam(defaultValue = "true") boolean recursive,

            @Parameter(description = "List every file, ignoring `fileman.logs.include-globs`. An explicit "
                    + "`pattern` still applies.",
                    example = "false") @RequestParam(defaultValue = "false") boolean allFiles,

            @Parameter(description = "Only files written at or after this time: a shorthand (`15m`, `2h`, "
                    + "`3d`), an ISO-8601 duration (`PT15M`), or an absolute instant.",
                    example = "2h") @RequestParam(required = false) String modifiedSince,

            @Parameter(description = "Order applied before the limit: `MODIFIED`, `SIZE` or `NAME`.",
                    example = "MODIFIED") @RequestParam(required = false) LogFileSortField sortBy,

            @Parameter(description = "Maximum number of files to return; capped by `fileman.logs.max-files`.",
                    example = "50") @RequestParam(required = false) Integer limit) {

        return this.logService.listFiles(pattern, recursive, allFiles, modifiedSince, sortBy, limit);
    }

    @GetMapping("/tail")
    @Operation(summary = "Tail a log file",
            description = """
                    Returns the last N lines of one log file. Equivalent to the `tail_log_file` MCP tool.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "The trailing lines of the file."),
            @ApiResponse(responseCode = "400",
                    description = "Path is blank, escapes the log root, or does not point at a readable file.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public LogContent tail(
            @Parameter(description = """
                    Path relative to the configured log directory, as returned by `/api/logs/files`. \
                    Absolute paths and paths containing `..` are rejected.""",
                    example = "app/application.log", required = true) @RequestParam String path,

            @Parameter(description = "Number of trailing lines; capped by `fileman.logs.max-lines`.",
                    example = "100") @RequestParam(required = false) Integer lines) {

        return this.logService.tail(path, lines);
    }

    @GetMapping("/content")
    @Operation(summary = "Read a window of lines from a log file",
            description = """
                    Returns `maxLines` lines starting at `fromLine`. Page by advancing `fromLine` by \
                    `lineCount` while `hasMore` is true. Equivalent to the `read_log_file` MCP tool.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "The requested window of lines."),
            @ApiResponse(responseCode = "400",
                    description = "Path is blank, escapes the log root, or does not point at a readable file.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public LogContent content(
            @Parameter(description = "Path relative to the configured log directory.",
                    example = "app/application.log", required = true) @RequestParam String path,

            @Parameter(description = "1-based line number to start at.",
                    example = "1") @RequestParam(required = false) Long fromLine,

            @Parameter(description = "Window size; capped by `fileman.logs.max-lines`.",
                    example = "200") @RequestParam(required = false) Integer maxLines) {

        return this.logService.read(path, fromLine, maxLines);
    }

    @GetMapping("/search")
    @Operation(summary = "Search the log directory",
            description = """
                    Searches every matching log file for lines matching `query`, returning each hit with its \
                    file, line number and optional context. Equivalent to the `search_logs` MCP tool.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Matches in file and line order."),
            @ApiResponse(responseCode = "400",
                    description = "Empty query, invalid regular expression or glob, or unreadable log directory.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public LogSearchResult search(
            @Parameter(description = "Text to look for; literal unless `regex` is true.",
                    example = "OutOfMemoryError", required = true) @RequestParam String query,

            @Parameter(description = "Interpret `query` as a Java regular expression.",
                    example = "false") @RequestParam(defaultValue = "false") boolean regex,

            @Parameter(description = "Case-insensitive matching.",
                    example = "true") @RequestParam(defaultValue = "true") boolean ignoreCase,

            @Parameter(description = "Optional file glob restricting which files are searched.",
                    example = "*.log") @RequestParam(required = false) String pattern,

            @Parameter(description = "Only search files written at or after this time. Skips whole files, "
                    + "not individual lines.",
                    example = "2h") @RequestParam(required = false) String modifiedSince,

            @Parameter(description = "Lines of context on each side of a match; capped by "
                    + "`fileman.logs.max-context-lines`.",
                    example = "3") @RequestParam(required = false) Integer contextLines,

            @Parameter(description = "Match limit; capped by `fileman.logs.max-matches`.",
                    example = "100") @RequestParam(required = false) Integer maxMatches) {

        return this.logService.search(query, regex, ignoreCase, pattern, modifiedSince, contextLines, maxMatches);
    }

    @GetMapping("/summary")
    @Operation(summary = "Frequency summary of log lines",
            description = """
                    Groups lines into normalised patterns and returns the most frequent, so a hundred \
                    thousand error lines come back as a handful of counted patterns. Timestamps, UUIDs, IP \
                    addresses and numbers are replaced with placeholders before grouping. Equivalent to the \
                    `summarize_logs` MCP tool.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Patterns, most frequent first."),
            @ApiResponse(responseCode = "400",
                    description = "Invalid regular expression or glob, or unreadable log directory.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public LogSummary summary(
            @Parameter(description = "Only count lines containing this text; omit to count every line.",
                    example = "ERROR") @RequestParam(required = false) String filter,

            @Parameter(description = "Interpret `filter` as a Java regular expression.",
                    example = "false") @RequestParam(defaultValue = "false") boolean regex,

            @Parameter(description = "Case-insensitive filtering.",
                    example = "true") @RequestParam(defaultValue = "true") boolean ignoreCase,

            @Parameter(description = "Optional file glob restricting which files are read.",
                    example = "*.log") @RequestParam(required = false) String pattern,

            @Parameter(description = "Only read files written at or after this time.",
                    example = "2h") @RequestParam(required = false) String modifiedSince,

            @Parameter(description = "How many patterns to return; capped by `fileman.logs.max-patterns`.",
                    example = "10") @RequestParam(required = false) Integer maxPatterns) {

        return this.logService.summarize(filter, regex, ignoreCase, pattern, modifiedSince, maxPatterns);
    }

    @GetMapping("/download")
    @Operation(summary = "Download a file",
            description = """
                    Streams one file verbatim as an attachment, with no size limit — this is how large logs \
                    and archives are pulled off the machine (`curl -OJ '.../download?path=app/app.log'`). \
                    A `*.gz` is returned still compressed. The MCP equivalent, `fetch_log_file`, inlines the \
                    bytes as base64 instead and is capped at `fileman.logs.max-inline-download-bytes`.""")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "The file, as an attachment."),
            @ApiResponse(responseCode = "400",
                    description = "Path is blank, escapes the log root, or does not point at a readable file.",
                    content = @io.swagger.v3.oas.annotations.media.Content)})
    public ResponseEntity<Resource> download(
            @Parameter(description = "Path relative to the configured log directory.",
                    example = "app/application.log", required = true) @RequestParam String path) {

        Path file = this.logService.fileForDownload(path);
        long length;
        try {
            length = Files.size(file);
        } catch (IOException ex) {
            throw new LogAccessException("failed to stat " + path + ": " + ex.getMessage());
        }
        // FileSystemResource streams, so a multi-gigabyte log never lands in heap.
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(length)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.getFileName().toString(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .body(new FileSystemResource(file));
    }

}
