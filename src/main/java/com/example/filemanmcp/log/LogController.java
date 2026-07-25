package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.LogContent;
import com.example.filemanmcp.log.model.LogFileInfo;
import com.example.filemanmcp.log.model.LogSearchResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST mirror of the log MCP tools, so the same functionality can be exercised with curl
 * or Swagger UI without an MCP client. It delegates to {@link LogService} and adds no
 * behaviour of its own.
 */
@RestController
@RequestMapping("/api/logs")
@Tag(name = "Logs", description = "Read-only access to the configured log directory. Mirrors the MCP log tools.")
public class LogController {

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @GetMapping("/files")
    @Operation(summary = "List log files",
            description = """
                    Lists the log files under the configured log directory, newest first. \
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

            @Parameter(description = "Maximum number of files to return; capped by `fileman.logs.max-files`.",
                    example = "50") @RequestParam(required = false) Integer limit) {

        return this.logService.listFiles(pattern, recursive, limit);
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

            @Parameter(description = "Lines of context on each side of a match; capped by "
                    + "`fileman.logs.max-context-lines`.",
                    example = "3") @RequestParam(required = false) Integer contextLines,

            @Parameter(description = "Match limit; capped by `fileman.logs.max-matches`.",
                    example = "100") @RequestParam(required = false) Integer maxMatches) {

        return this.logService.search(query, regex, ignoreCase, pattern, contextLines, maxMatches);
    }

}
