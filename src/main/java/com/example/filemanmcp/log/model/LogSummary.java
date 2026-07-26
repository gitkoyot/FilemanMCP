package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * What the log directory mostly says, as counted patterns rather than raw lines.
 *
 * <p>
 * The point of this shape is that it stays small however large the logs are: a hundred
 * thousand matching lines come back as a handful of patterns with counts, which is what a
 * diagnosis actually needs. Raw lines remain one {@code search_logs} call away.
 *
 * @param filter           the line filter that was applied, or null when every line was counted
 * @param regex            whether the filter was treated as a regular expression
 * @param filesScanned     number of files read
 * @param filesSkipped     number of files skipped for exceeding
 *                         {@code fileman.logs.max-file-size-bytes}
 * @param linesScanned     total lines read
 * @param matchedLines     lines that passed the filter and were counted
 * @param distinctPatterns how many distinct patterns were found in total, which may be far
 *                         more than the number returned
 * @param truncated        true when the distinct-pattern guard was hit, meaning rarer patterns
 *                         after that point were not tracked; counts for patterns already known
 *                         stayed accurate
 * @param patterns         the most frequent patterns, most frequent first
 */
@Schema(description = "Frequency summary of log lines, grouped into normalised patterns.")
public record LogSummary(@Schema(description = "The applied line filter, or null for all lines.",
        example = "ERROR") String filter,

                         @Schema(description = "Whether the filter was a regular expression.") boolean regex,

                         @Schema(description = "Number of files read.", example = "12") int filesScanned,

                         @Schema(description = "Number of files skipped for exceeding the size limit.",
                                 example = "0") int filesSkipped,

                         @Schema(description = "Total lines read.", example = "1840233") long linesScanned,

                         @Schema(description = "Lines that passed the filter and were counted.",
                                 example = "5127") long matchedLines,

                         @Schema(description = "Total number of distinct patterns found.",
                                 example = "34") int distinctPatterns,

                         @Schema(description = "True when the distinct-pattern guard stopped new patterns "
                                 + "being tracked.") boolean truncated,

                         @Schema(description = "The most frequent patterns, most frequent first.")
                         List<LogPattern> patterns) {
}
