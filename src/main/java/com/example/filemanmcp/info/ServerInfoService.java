package com.example.filemanmcp.info;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.info.model.ServerInfo;
import com.example.filemanmcp.log.LogService;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import oshi.SystemInfo;

import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;

/**
 * Reports who this agent is.
 *
 * <p>
 * The name and version are read from the same {@code spring.ai.mcp.server.*} properties the
 * MCP handshake advertises, rather than duplicated into our own configuration — one source
 * of truth, so the name a client sees in its server list is the name this tool returns.
 */
@Service
public class ServerInfoService {

    private final Environment environment;

    private final LogsProperties logsProperties;

    private final LogService logService;

    private final SystemInfo systemInfo;

    private final Instant startedAt = Instant.now();

    public ServerInfoService(Environment environment, LogsProperties logsProperties, LogService logService,
                             SystemInfo systemInfo) {
        this.environment = environment;
        this.logsProperties = logsProperties;
        this.logService = logService;
        this.systemInfo = systemInfo;
    }

    public ServerInfo info() {
        java.nio.file.Path root = this.logsProperties.getDirectory().toAbsolutePath().normalize();
        return new ServerInfo(this.environment.getProperty("spring.ai.mcp.server.name", "fileman-mcp"),
                this.environment.getProperty("spring.ai.mcp.server.version", "unknown"),
                this.systemInfo.getOperatingSystem().getNetworkParams().getHostName(), root.toString(),
                Files.isDirectory(root), this.environment
                .getProperty("spring.ai.mcp.server.streamable-http.mcp-endpoint", "/mcp"),
                this.logService.searchEngine(), this.startedAt.toString(),
                Duration.between(this.startedAt, Instant.now()).toSeconds());
    }

}
