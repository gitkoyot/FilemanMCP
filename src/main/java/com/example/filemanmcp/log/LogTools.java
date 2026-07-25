package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.LogContent;
import com.example.filemanmcp.log.model.LogFileInfo;
import com.example.filemanmcp.log.model.LogSearchResult;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MCP tools for log investigation.
 *
 * <p>
 * All four are read-only and confined to the directory configured as
 * {@code fileman.logs.directory}. The descriptions are written for a model rather than
 * for a developer: they say when to reach for the tool and how it composes with the
 * others, because that is what determines whether the model picks the right one.
 *
 * <p>
 * The intended workflow is {@code list_log_files} to discover, {@code search_logs} to
 * locate, {@code read_log_file} to read around the hit, and {@code tail_log_file} for
 * "what is happening right now".
 */
@Component
public class LogTools {

    private final LogService logService;

    public LogTools(LogService logService) {
        this.logService = logService;
    }

    @McpTool(name = "list_log_files",
            description = """
                    List the log files available on this machine, newest first. Start here when you do not \
                    yet know which file to look at. Returns each file's path relative to the configured log \
                    directory, its size, and when it was last written; use that path with read_log_file, \
                    tail_log_file or search_logs.""",
            annotations = @McpTool.McpAnnotations(title = "List log files", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<LogFileInfo> listLogFiles(
            @McpToolParam(required = false,
                    description = """
                            Optional file glob. Without a slash it filters on the file name (e.g. "*.log", \
                            "nginx-error*"); with a slash it filters on the path relative to the log root \
                            (e.g. "nginx/*.log"). Omit to use the server's configured defaults.""") String pattern,

            @McpToolParam(required = false,
                    description = "Descend into sub-directories. Defaults to true.") Boolean recursive,

            @McpToolParam(required = false,
                    description = "Maximum number of files to return. Defaults to the server limit.") Integer limit) {

        return this.logService.listFiles(pattern, recursive == null || recursive, limit);
    }

    @McpTool(name = "tail_log_file",
            description = """
                    Read the last N lines of one log file. This is the fastest way to see what a service is \
                    doing right now, or what it printed just before it died. Use list_log_files first if you \
                    do not know the exact path.""",
            annotations = @McpTool.McpAnnotations(title = "Tail a log file", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public LogContent tailLogFile(
            @McpToolParam(description = """
                    Path of the log file relative to the configured log directory, exactly as returned by \
                    list_log_files (e.g. "app/application.log"). Absolute paths and paths containing ".." \
                    are rejected.""") String path,

            @McpToolParam(required = false,
                    description = "Number of trailing lines. Defaults to 100, capped by the server limit.") Integer lines) {

        return this.logService.tail(path, lines);
    }

    @McpTool(name = "read_log_file",
            description = """
                    Read a window of lines from one log file, starting at a given line number. Use this to \
                    page through a file, or to read further around a hit returned by search_logs. The \
                    response reports whether more lines follow, so you can page by advancing fromLine by \
                    lineCount.""",
            annotations = @McpTool.McpAnnotations(title = "Read a log file", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public LogContent readLogFile(
            @McpToolParam(description = """
                    Path of the log file relative to the configured log directory (e.g. \
                    "app/application.log").""") String path,

            @McpToolParam(required = false,
                    description = "1-based line number to start at. Defaults to 1 (start of file).") Long fromLine,

            @McpToolParam(required = false,
                    description = "Number of lines to return. Defaults to 200, capped by the server limit.") Integer maxLines) {

        return this.logService.read(path, fromLine, maxLines);
    }

    @McpTool(name = "search_logs",
            description = """
                    Search across the log files for lines matching a query, returning each hit with its file, \
                    line number and optional surrounding context. This is the main diagnostic tool: use it to \
                    find stack traces, error codes, request ids or timestamps without knowing which file they \
                    are in. Matching is case-insensitive by default. Set contextLines to see what happened \
                    around each hit; follow up with read_log_file to read further.""",
            annotations = @McpTool.McpAnnotations(title = "Search logs", readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public LogSearchResult searchLogs(
            @McpToolParam(description = """
                    Text to look for. Treated as a literal string unless regex is true \
                    (e.g. "OutOfMemoryError", "trace-id=abc123").""") String query,

            @McpToolParam(required = false,
                    description = """
                            Interpret query as a Java regular expression (e.g. "ERROR.*timeout"). \
                            Defaults to false.""") Boolean regex,

            @McpToolParam(required = false,
                    description = "Case-insensitive matching. Defaults to true.") Boolean ignoreCase,

            @McpToolParam(required = false,
                    description = """
                            Optional file glob restricting which files are searched; same semantics as the \
                            pattern of list_log_files.""") String pattern,

            @McpToolParam(required = false,
                    description = """
                            Number of lines of context to return on each side of a match. Defaults to 0. \
                            Use 3-10 when reading stack traces.""") Integer contextLines,

            @McpToolParam(required = false,
                    description = """
                            Maximum number of matches. Defaults to 100. When the response has truncated=true, \
                            narrow the query or the pattern.""") Integer maxMatches) {

        return this.logService.search(query, regex, ignoreCase, pattern, contextLines, maxMatches);
    }

}
