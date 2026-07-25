package com.example.filemanmcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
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
    private List<String> includeGlobs = List.of("*.log", "*.txt", "*.out");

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

}
