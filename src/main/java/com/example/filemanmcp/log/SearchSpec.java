package com.example.filemanmcp.log;

/**
 * A validated, clamped search request, ready to hand to a {@link LogSearcher}.
 *
 * <p>
 * It exists so the two search engines receive identical, already-checked input: the query
 * has been rejected if empty, the regular expression has been compiled once to prove it is
 * valid, and the numeric bounds have been clamped to the configured maxima. Neither engine
 * re-validates.
 *
 * @param query        literal text, or a regular expression when {@code regex} is true
 * @param regex        whether {@code query} is a regular expression
 * @param ignoreCase   whether matching is case-insensitive
 * @param contextLines lines of context to return on each side of a match, {@code >= 0}
 * @param maxMatches   total match limit across all files, {@code >= 1}
 */
record SearchSpec(String query, boolean regex, boolean ignoreCase, int contextLines, int maxMatches) {
}
