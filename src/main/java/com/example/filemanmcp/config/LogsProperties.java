package com.example.filemanmcp.config;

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
 */
@ConfigurationProperties(prefix = "fileman.logs")
public class LogsProperties {

    /**
     * Root directory containing the log files. All other paths are relative to it.
     */
    private Path directory = Path.of("logs");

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

    public Path getDirectory() {
        return this.directory;
    }

    public void setDirectory(Path directory) {
        this.directory = directory;
    }

    public List<String> getIncludeGlobs() {
        return this.includeGlobs;
    }

    public void setIncludeGlobs(List<String> includeGlobs) {
        this.includeGlobs = includeGlobs;
    }

    public int getMaxLines() {
        return this.maxLines;
    }

    public void setMaxLines(int maxLines) {
        this.maxLines = maxLines;
    }

    public int getMaxFiles() {
        return this.maxFiles;
    }

    public void setMaxFiles(int maxFiles) {
        this.maxFiles = maxFiles;
    }

    public int getMaxMatches() {
        return this.maxMatches;
    }

    public void setMaxMatches(int maxMatches) {
        this.maxMatches = maxMatches;
    }

    public int getMaxContextLines() {
        return this.maxContextLines;
    }

    public void setMaxContextLines(int maxContextLines) {
        this.maxContextLines = maxContextLines;
    }

    public long getMaxFileSizeBytes() {
        return this.maxFileSizeBytes;
    }

    public void setMaxFileSizeBytes(long maxFileSizeBytes) {
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public long getMaxInlineDownloadBytes() {
        return this.maxInlineDownloadBytes;
    }

    public void setMaxInlineDownloadBytes(long maxInlineDownloadBytes) {
        this.maxInlineDownloadBytes = maxInlineDownloadBytes;
    }

    public boolean isSystemGrepEnabled() {
        return this.systemGrepEnabled;
    }

    public void setSystemGrepEnabled(boolean systemGrepEnabled) {
        this.systemGrepEnabled = systemGrepEnabled;
    }

    public String getGrepCommand() {
        return this.grepCommand;
    }

    public void setGrepCommand(String grepCommand) {
        this.grepCommand = grepCommand;
    }

    public String getZgrepCommand() {
        return this.zgrepCommand;
    }

    public void setZgrepCommand(String zgrepCommand) {
        this.zgrepCommand = zgrepCommand;
    }

    public Duration getGrepTimeout() {
        return this.grepTimeout;
    }

    public void setGrepTimeout(Duration grepTimeout) {
        this.grepTimeout = grepTimeout;
    }

}
