package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * A single line matching a search, optionally surrounded by context.
 *
 * @param path       path relative to the log root
 * @param lineNumber 1-based line number of the matching line
 * @param line       the matching line
 * @param before     up to {@code contextLines} lines immediately preceding the match
 * @param after      up to {@code contextLines} lines immediately following the match
 */
@Schema(description = "A log line matching the search query, with optional surrounding context.")
public record LogSearchMatch(@Schema(description = "Path relative to the configured log root.",
        example = "app/application.log") String path,

                             @Schema(description = "1-based line number of the matching line.", example = "1204") long lineNumber,

                             @Schema(description = "The matching line.") String line,

                             @Schema(description = "Lines immediately before the match.") List<String> before,

                             @Schema(description = "Lines immediately after the match.") List<String> after) {
}
