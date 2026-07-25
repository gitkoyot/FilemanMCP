package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * A contiguous slice of lines from one log file.
 *
 * @param path      path relative to the log root
 * @param firstLine 1-based number of the first returned line, or 0 when the file is empty
 * @param lineCount number of returned lines
 * @param hasMore   whether more lines exist beyond this slice (before it for a tail, after
 *                  it for a range read)
 * @param lines     the lines themselves, without trailing line separators
 */
@Schema(description = "A slice of lines from a single log file.")
public record LogContent(@Schema(description = "Path relative to the configured log root.",
        example = "app/application.log") String path,

                         @Schema(description = "1-based line number of the first returned line; 0 when the file is empty.",
                                 example = "1841") long firstLine,

                         @Schema(description = "Number of returned lines.", example = "100") int lineCount,

                         @Schema(description = "True when further lines exist outside the returned slice.") boolean hasMore,

                         @Schema(description = "The returned lines, in file order, without line separators.") List<String> lines) {
}
