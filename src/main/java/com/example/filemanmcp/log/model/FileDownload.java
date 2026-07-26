package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A file's bytes, inlined as base64 so an MCP client can write them to disk.
 *
 * <p>
 * This exists for small files — a config snapshot, a short stack trace, one rotated log.
 * Base64 inflates the payload by a third and it all lands in the model's context window, so
 * the size is capped by {@code fileman.logs.max-inline-download-bytes}. For anything larger
 * use {@link #downloadPath()}, which streams.
 *
 * @param path          path relative to the log root
 * @param sizeBytes     size of the file on disk, before base64 encoding
 * @param contentBase64 the complete file contents, base64-encoded
 * @param downloadPath  REST path that streams the same file without the size limit, for the
 *                      caller to hand to {@code curl} or a browser
 */
@Schema(description = "File contents inlined as base64, for writing to disk client-side.")
public record FileDownload(@Schema(description = "Path relative to the configured log root.",
        example = "app/application.log.1.gz") String path,

                           @Schema(description = "Size of the file on disk in bytes, before base64 encoding.",
                                   example = "20480") long sizeBytes,

                           @Schema(description = "Complete file contents, base64-encoded.") String contentBase64,

                           @Schema(description = "REST path streaming the same file, with no size limit.",
                                   example = "/api/logs/download?path=app/application.log.1.gz") String downloadPath) {
}
