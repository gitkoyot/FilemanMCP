package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One recurring kind of log line, and how often it occurred.
 *
 * <p>
 * {@code firstLine} and {@code lastLine} are there so this can be followed up: feed the path
 * and line number to {@code read_log_file} to see the real lines with their real context.
 *
 * @param pattern        the normalised shape shared by every occurrence, with timestamps,
 *                       identifiers and numbers replaced by placeholders
 * @param count          how many lines collapsed into this pattern
 * @param example        one real line, verbatim, shortened if very long
 * @param firstPath      file holding the first occurrence
 * @param firstLine      line number of the first occurrence
 * @param firstTimestamp timestamp of the first occurrence exactly as written in the log, or
 *                       null when the line does not start with a recognisable one
 * @param lastPath       file holding the last occurrence
 * @param lastLine       line number of the last occurrence
 * @param lastTimestamp  timestamp of the last occurrence as written, or null
 */
@Schema(description = "A recurring kind of log line, with its frequency and where to find it.")
public record LogPattern(@Schema(description = "Normalised shape shared by every occurrence.",
        example = "<TS> ERROR order <N> failed for user <UUID> after <N>ms") String pattern,

                         @Schema(description = "How many lines collapsed into this pattern.",
                                 example = "4312") long count,

                         @Schema(description = "One real line, verbatim.") String example,

                         @Schema(description = "File holding the first occurrence.",
                                 example = "app/application.log") String firstPath,

                         @Schema(description = "Line number of the first occurrence.",
                                 example = "1204") long firstLine,

                         @Schema(description = "Timestamp of the first occurrence as written, or null.",
                                 example = "2026-07-26 09:02:11,004") String firstTimestamp,

                         @Schema(description = "File holding the last occurrence.",
                                 example = "app/application.log") String lastPath,

                         @Schema(description = "Line number of the last occurrence.",
                                 example = "98233") long lastLine,

                         @Schema(description = "Timestamp of the last occurrence as written, or null.",
                                 example = "2026-07-26 09:47:52,881") String lastTimestamp) {
}
