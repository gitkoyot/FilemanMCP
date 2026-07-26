package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Outcome of a search across the log directory.
 *
 * @param query the query that was executed
 * @param regex whether the query was treated as a regular expression
 * @param engine which engine ran: {@code grep} (system binary) or {@code java} (built-in
 * scanner). Reported so a surprising result can be attributed to the right implementation.
 * @param filesScanned number of files actually read
 * @param filesSkipped number of files skipped because they exceeded
 * {@code fileman.logs.max-file-size-bytes}
 * @param matchCount number of returned matches
 * @param truncated true when the match limit was reached and further matches may exist
 * @param matches the matches, in file and line order
 */
@Schema(description = "Result of a search across the configured log directory.")
public record LogSearchResult(@Schema(description = "The executed query.",
        example = "OutOfMemoryError") String query,

                              @Schema(description = "Whether the query was interpreted as a regular expression.")
                              boolean regex,

                              @Schema(description = "Engine that ran the search: 'grep' or 'java'.",
                                      example = "grep") String engine,

                              @Schema(description = "Number of files read.", example = "12") int filesScanned,

                              @Schema(description = "Number of files skipped for exceeding the configured size limit.",
                                      example = "1") int filesSkipped,

                              @Schema(description = "Number of returned matches.", example = "37") int matchCount,

                              @Schema(description = "True when the match limit was hit and more matches may exist.")
                              boolean truncated,

                              @Schema(description = "The matches, in file and line order.")
                              List<LogSearchMatch> matches) {
}
