package com.example.filemanmcp.info;

import com.example.filemanmcp.info.model.ServerInfo;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

/**
 * MCP tool answering "which machine am I talking to?".
 */
@Component
public class ServerInfoTools {

    private final ServerInfoService serverInfoService;

    public ServerInfoTools(ServerInfoService serverInfoService) {
        this.serverInfoService = serverInfoService;
    }

    @McpTool(name = "get_server_info",
            description = """
                    Get this server's name and what it can see: the host it runs on, the single log directory \
                    it is allowed to read, whether that directory is currently readable, the MCP endpoint, and \
                    which search engine (grep or java) its searches use. Call this first when several \
                    fileman servers are registered and you need to confirm which machine you are about to \
                    inspect, or when a search returns nothing and you want to check that the log directory is \
                    the one you expected.""",
            annotations = @McpTool.McpAnnotations(title = "Get server info", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ServerInfo getServerInfo() {
        return this.serverInfoService.info();
    }

}
