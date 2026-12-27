package com.example.filemanmcp.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Configuration of the log directory the server is allowed to read.
 *
 * <p>
 * Bound from the {@code fileman.logs.*} keys in {@code application.yml}. The
 * {@link #getDirectory() directory} is the single root the server may touch; every path
 * accepted by a tool or endpoint is resolved relative to it and rejected if it escapes
 * (see {@code LogPathResolver}).
 *
 * <p>
 * This is a mutable class rather than a record on purpose: a partial {@code application.yml}
 * still binds, leaving the defaults below in place, and tests can construct it with
 * {@code new} and override a single value. Keep the Javadoc on each field — the
 * configuration-processor turns it into IDE autocompletion metadata.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "fileman.logs")
public class LogsProperties {

    /**
     * Root directory containing the log files. All other paths are relative to it.
     *
     * <p>
     * Defaults to the {@code sample_logs} fixture committed with this project so a fresh
     * checkout has something to read. Point it at a real directory on a real host.
     */
    private Path directory = Path.of("sample_logs");

    /**
     * Glob patterns deciding which files count as log files when no explicit pattern is
     * supplied by the caller. A pattern without {@code /} is matched against the file
     * name, otherwise against the path relative to {@link #directory}.
     */
    private List<String> includeGlobs = List.of("*.log", "*.txt", "*.out", "*.gz");

    /**
     * Hard upper bound on the number of lines a single read/tail call may return.
     */
    private int maxLines = 2000;

    /**
     * Hard upper bound on the number of files a single listing may return.
     */
    private int maxFiles = 500;

    /**
     * Hard upper bound on the number of matches a single search may return.
     */
    private int maxMatches = 500;

    /**
     * Hard upper bound on the number of context lines returned around a search match.
     */
    private int maxContextLines = 20;

    /**
     * Hard upper bound on the number of patterns a single summary may return.
     */
    private int maxPatterns = 100;

    /**
     * Memory guard for summarising: once this many distinct patterns have been seen, new
     * ones stop being tracked and the summary is flagged as truncated. Counts for patterns
     * already known stay exact, so a flooding pattern is never the one that gets dropped.
     */
    private int maxDistinctPatterns = 50_000;

    /**
     * Files larger than this are skipped during search to keep call latency bounded.
     */
    private long maxFileSizeBytes = 1024L * 1024L * 1024L;

    /**
     * Hard upper bound on the size of a file the base64 fetch tool will inline. Larger
     * files must be pulled through the streaming REST download endpoint instead, because
     * inlining them would blow up the model's context window.
     */
    private long maxInlineDownloadBytes = 5L * 1024L * 1024L;

    /**
     * Use the system {@code grep} / {@code zgrep} binaries for searching instead of the
     * built-in Java scanner. Falls back to the Java scanner automatically when the binary
     * is missing, so this can stay true on Windows.
     */
    private boolean systemGrepEnabled = true;

    /**
     * Name of, or absolute path to, the {@code grep} binary used for uncompressed files.
     */
    private String grepCommand = "grep";

    /**
     * Name of, or absolute path to, the {@code zgrep} binary used for {@code *.gz} files.
     */
    private String zgrepCommand = "zgrep";

    /**
     * How long a single grep invocation may run before it is killed and the search fails.
     */
    private Duration grepTimeout = Duration.ofSeconds(30);

}
