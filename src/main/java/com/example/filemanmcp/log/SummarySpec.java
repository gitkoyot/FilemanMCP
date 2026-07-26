package com.example.filemanmcp.log;

/**
 * A validated, clamped summarisation request.
 *
 * @param filter          optional literal text or regular expression a line must contain to be
 *                        counted; null or blank counts every line
 * @param regex           whether {@code filter} is a regular expression
 * @param ignoreCase      whether the filter is case-insensitive
 * @param maxPatterns     how many of the most frequent patterns to return, {@code >= 1}
 * @param maxDistinctKeys memory guard: once this many distinct patterns have been seen, new
 *                        ones stop being tracked and the result is flagged as truncated
 */
record SummarySpec(String filter, boolean regex, boolean ignoreCase, int maxPatterns, int maxDistinctKeys) {
}
