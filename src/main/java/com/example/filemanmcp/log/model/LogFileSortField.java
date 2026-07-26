package com.example.filemanmcp.log.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Ordering applied to a file listing before the result limit, so the limit keeps the
 * interesting files rather than an arbitrary slice.
 */
@Schema(description = "Sort order for a file listing.")
public enum LogFileSortField {

    /**
     * Most recently written first. The default: during an incident the newest file is
     * almost always the one to open.
     */
    MODIFIED,

    /**
     * Largest first. This is how you find what filled the disk.
     */
    SIZE,

    /**
     * Case-insensitive ascending path.
     */
    NAME

}
