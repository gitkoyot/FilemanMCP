package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One log file discovered under the configured log root.
 *
 * @param path                    path relative to the log root; feed this back into read/tail/search calls
 * @param sizeBytes               size of the file in bytes
 * @param lastModifiedEpochMillis last modification time as epoch milliseconds, for sorting
 * @param lastModified            last modification time as an ISO-8601 instant, for reading
 */
@Schema(description = "A log file inside the configured log directory.")
public record LogFileInfo(@Schema(description = "Path relative to the configured log root.",
        example = "app/application.log") String path,

                          @Schema(description = "File size in bytes.", example = "104857600") long sizeBytes,

                          @Schema(description = "Last modification time as epoch milliseconds.",
                                  example = "1753300000000") long lastModifiedEpochMillis,

                          @Schema(description = "Last modification time, ISO-8601.",
                                  example = "2026-07-24T09:15:00Z") String lastModified) {
}
