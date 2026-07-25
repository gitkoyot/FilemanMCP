package com.example.filemanmcp.log;

/**
 * Thrown when a caller asks for something the server may not or cannot give: a path
 * outside the configured log root, a missing file, an invalid regular expression, or an
 * unreadable log directory.
 *
 * <p>
 * The message is surfaced verbatim to MCP clients and REST callers, so it must stay free
 * of internal detail beyond the configured log root, which the caller already knows.
 */
public class LogAccessException extends RuntimeException {

    public LogAccessException(String message) {
        super(message);
    }

}
