package com.example.filemanmcp.info;

import com.example.filemanmcp.info.model.ServerInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST mirror of the server info MCP tool. Delegates to {@link ServerInfoService} and adds
 * no behaviour of its own.
 */
@RestController
@RequestMapping("/api/server")
@Tag(name = "Server", description = "Identity and configuration of this agent instance. Mirrors get_server_info.")
public class ServerInfoController {

    private final ServerInfoService serverInfoService;

    public ServerInfoController(ServerInfoService serverInfoService) {
        this.serverInfoService = serverInfoService;
    }

    @GetMapping("/info")
    @Operation(summary = "Server name and configuration",
            description = """
                    Returns the server name, host, log directory and its readability, MCP endpoint, active \
                    search engine and uptime. Useful as a liveness check and to confirm which machine an \
                    endpoint belongs to. Equivalent to the `get_server_info` MCP tool.""")
    @ApiResponse(responseCode = "200", description = "Identity and configuration of this instance.")
    public ServerInfo info() {
        return this.serverInfoService.info();
    }

}
