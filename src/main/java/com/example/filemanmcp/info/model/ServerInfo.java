package com.example.filemanmcp.info.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Identity and configuration of this agent instance.
 *
 * <p>
 * One agent runs per machine, so a client with several of them registered needs a way to
 * confirm which one it is talking to before it acts on an answer. That is what this is for:
 * the name and host say <em>who</em>, and the log directory and search engine say
 * <em>what it can see and how</em>, which is usually the next question when a search comes
 * back empty.
 *
 * @param name                 server name as advertised to MCP clients ({@code spring.ai.mcp.server.name})
 * @param version              server version
 * @param hostname             host the agent runs on
 * @param logDirectory         absolute path of the one directory this instance may read
 * @param logDirectoryReadable whether that directory currently exists and is readable
 * @param mcpEndpoint          path serving the MCP protocol
 * @param searchEngine         engine that searches will use: {@code grep} or {@code java}
 * @param startedAt            when this instance started, ISO-8601
 * @param uptimeSeconds        seconds since start
 */
@Schema(description = "Identity and configuration of this agent instance.")
public record ServerInfo(@Schema(description = "Server name advertised to MCP clients.",
        example = "fileman-mcp") String name,

                         @Schema(description = "Server version.", example = "0.0.1") String version,

                         @Schema(description = "Host the agent runs on.", example = "app-prod-01") String hostname,

                         @Schema(description = "Absolute path of the only readable log directory.",
                                 example = "/var/log/myapp") String logDirectory,

                         @Schema(description = "Whether the log directory exists and is readable right now.")
                         boolean logDirectoryReadable,

                         @Schema(description = "Path serving the MCP protocol.", example = "/mcp") String mcpEndpoint,

                         @Schema(description = "Engine used for searches: 'grep' or 'java'.",
                                 example = "grep") String searchEngine,

                         @Schema(description = "Start time, ISO-8601.",
                                 example = "2026-07-25T08:00:00Z") String startedAt,

                         @Schema(description = "Seconds since start.", example = "3600") long uptimeSeconds) {
}
