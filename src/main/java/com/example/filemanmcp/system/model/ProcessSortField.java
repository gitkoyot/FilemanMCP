package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Ordering applied to a process listing before the result limit is applied, so the limit
 * keeps the interesting processes rather than an arbitrary slice.
 */
@Schema(description = "Sort order for a process listing.")
public enum ProcessSortField {

    /**
     * Highest CPU share first. The default: it answers "what is eating the box?".
     */
    CPU,

    /**
     * Largest resident memory first.
     */
    MEMORY,

    /**
     * Ascending process id.
     */
    PID,

    /**
     * Case-insensitive ascending executable name.
     */
    NAME,

    /**
     * Most recently started first.
     */
    START_TIME

}
