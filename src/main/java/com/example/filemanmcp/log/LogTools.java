package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.*;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MCP tools for log investigation.
 *
 * <p>
 * All five are read-only and confined to the directory configured as
 * {@code fileman.logs.directory}. The descriptions are written for a model rather than
 * for a developer: they say when to reach for the tool and how it composes with the
 * others, because that is what determines whether the model picks the right one.
 *
 * <p>
 * The intended workflow is {@code list_log_files} to discover, {@code summarize_logs} to see
 * what the log is full of, {@code search_logs} to locate specific hits, {@code read_log_file}
 * to read around one, and {@code tail_log_file} for "what is happening right now".
 * {@code fetch_log_file} is the odd one out: it hands the raw bytes back so the client can
 * save a copy.
 */
@RequiredArgsConstructor
@Component
public class LogTools {

    private final LogService logService;

    @McpTool(name = "list_log_files",
            description = """
                    List the files available on this machine, newest first. Start here when you do not yet \
                    know which file to look at. By default only files that look like logs are listed \
                    (*.log, *.txt, *.out, *.gz by configuration); set allFiles=true to see everything in the \
                    directory regardless of extension. Returns each file's path relative to the configured \
                    log directory, its size, and when it was last written; use that path with read_log_file, \
                    tail_log_file, search_logs or fetch_log_file.""",
            annotations = @McpTool.McpAnnotations(title = "List files", readOnlyHint = true,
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
                    description = """
                            List every file, ignoring the server's log-extension filter. Use this to see \
                            what is actually in the directory, e.g. config files or archives sitting \
                            alongside the logs. Defaults to false. An explicit pattern always wins over \
                            this flag.""") Boolean allFiles,

            @McpToolParam(required = false,
                    description = """
                            Only files written at or after this time. Easiest form is a shorthand like \
                            "15m", "2h" or "3d" meaning "within the last ...". Also accepts an ISO-8601 \
                            duration ("PT15M") or an absolute instant ("2026-07-26T09:00:00Z"). Omit for \
                            no time limit.""") String modifiedSince,

            @McpToolParam(required = false,
                    description = """
                            Order applied before the limit, so the limit keeps the interesting files: \
                            MODIFIED (default, newest first), SIZE (largest first - use this to find what \
                            filled the disk) or NAME.""") LogFileSortField sortBy,

            @McpToolParam(required = false,
                    description = "Maximum number of files to return. Defaults to the server limit.") Integer limit) {

        return this.logService.listFiles(pattern, recursive == null || recursive, Boolean.TRUE.equals(allFiles),
                modifiedSince, sortBy, limit);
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
                    around each hit; follow up with read_log_file to read further. Rotated *.gz files are \
                    searched too, decompressed on the fly. The response reports which engine ran (grep or \
                    java) and how many files were scanned or skipped.""",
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
                            Only search files written at or after this time, e.g. "15m", "2h", "3d", or an \
                            absolute instant. This skips whole files rather than individual lines, which is \
                            what makes a search fast in a directory holding months of rotated logs. Note \
                            the consequence: an old file that is still being appended to is included in \
                            full, so matches older than the window can still come back.""") String modifiedSince,

            @McpToolParam(required = false,
                    description = """
                            Number of lines of context to return on each side of a match. Defaults to 0. \
                            Use 3-10 when reading stack traces.""") Integer contextLines,

            @McpToolParam(required = false,
                    description = """
                            Maximum number of matches. Defaults to 100. When the response has truncated=true, \
                            narrow the query or the pattern.""") Integer maxMatches) {

        return this.logService.search(query, regex, ignoreCase, pattern, modifiedSince, contextLines, maxMatches);
    }

    @McpTool(name = "summarize_logs",
            description = """
                    Count how often each kind of line occurs, instead of returning the lines. Reach for this \
                    before search_logs whenever you do not yet know what is wrong, or when a search came \
                    back truncated: it turns a hundred thousand error lines into a handful of patterns with \
                    counts, so you can see that one exception happened 4312 times and another twice. Lines \
                    are grouped by replacing timestamps, UUIDs, IP addresses and numbers with placeholders, \
                    so occurrences differing only in those details collapse together. Pass filter="ERROR" \
                    or filter="Exception" to summarise only failures; omit it to see what the log is mostly \
                    made of. Each pattern reports the file and line number of its first and last \
                    occurrence - feed those to read_log_file to see the real lines.""",
            annotations = @McpTool.McpAnnotations(title = "Summarize logs", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public LogSummary summarizeLogs(
            @McpToolParam(required = false,
                    description = """
                            Only count lines containing this text, e.g. "ERROR", "Exception", "timeout". \
                            Omit to count every line.""") String filter,

            @McpToolParam(required = false,
                    description = "Interpret filter as a Java regular expression. Defaults to false.") Boolean regex,

            @McpToolParam(required = false,
                    description = "Case-insensitive filtering. Defaults to true.") Boolean ignoreCase,

            @McpToolParam(required = false,
                    description = """
                            Optional file glob restricting which files are read; same semantics as the \
                            pattern of list_log_files.""") String pattern,

            @McpToolParam(required = false,
                    description = """
                            Only read files written at or after this time, e.g. "15m", "2h", "3d". Use this \
                            to answer "what started going wrong recently".""") String modifiedSince,

            @McpToolParam(required = false,
                    description = """
                            How many of the most frequent patterns to return. Defaults to 10, which is \
                            usually enough to see the shape of the problem.""") Integer maxPatterns) {

        return this.logService.summarize(filter, regex, ignoreCase, pattern, modifiedSince, maxPatterns);
    }

    @McpTool(name = "fetch_log_file",
            description = """
                    Download a whole file, returned base64-encoded so it can be written to disk verbatim. \
                    Use this when the user wants to keep a copy of a log rather than read it in the \
                    conversation — a *.gz comes back still compressed, giving a byte-identical copy. Only \
                    small files are allowed, because the encoded bytes go through the conversation; for a \
                    large file the call fails with a message naming the streaming download URL to use \
                    instead, and the same URL is always returned in downloadPath. To read a file rather than \
                    save it, use read_log_file or tail_log_file.""",
            annotations = @McpTool.McpAnnotations(title = "Fetch a file", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public FileDownload fetchLogFile(
            @McpToolParam(description = """
                    Path of the file relative to the configured log directory, as returned by \
                    list_log_files (e.g. "app/application.log.1.gz").""") String path) {

        return this.logService.download(path);
    }

}
