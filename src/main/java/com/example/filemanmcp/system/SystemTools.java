package com.example.filemanmcp.system;

import com.example.filemanmcp.system.model.FileStoreInfo;
import com.example.filemanmcp.system.model.ProcessInfo;
import com.example.filemanmcp.system.model.ProcessSortField;
import com.example.filemanmcp.system.model.SystemMetrics;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MCP tools reporting on the host the agent runs on.
 *
 * <p>
 * Both tools are read-only. Neither is idempotent in the MCP sense: every call samples the
 * machine afresh, so two calls a second apart legitimately return different numbers.
 */
@RequiredArgsConstructor
@Component
public class SystemTools {

    private final SystemService systemService;

    @McpTool(name = "get_system_metrics",
            description = """
                    Get current CPU and memory usage of this machine, plus OS version, uptime and process \
                    and thread counts. Start here when asked whether a machine is healthy, overloaded or \
                    running out of memory. CPU figures are sampled over a short interval, so this call takes \
                    roughly half a second. If usage is high, follow up with list_processes to see which \
                    process is responsible.""",
            annotations = @McpTool.McpAnnotations(title = "Get system metrics", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public SystemMetrics getSystemMetrics() {
        return this.systemService.metrics();
    }

    @McpTool(name = "get_disk_usage",
            description = """
                    Get free and used space, and inode usage, for every mounted file system, fullest first. \
                    A full disk is one of the most common reasons a healthy-looking machine stops working, \
                    and unlike CPU and memory this needs no sampling, so it is the cheapest check here - \
                    worth calling early when a service is failing for no obvious reason. Watch two things \
                    besides usedPercent: usableBytes, which is what an unprivileged process can actually \
                    write and is smaller than the free space because of reserved blocks, and \
                    inodeUsedPercent, because a file system with free space but no free inodes fails writes \
                    exactly like a full one. The file system holding this server's log directory is flagged \
                    with containsLogDirectory.""",
            annotations = @McpTool.McpAnnotations(title = "Get disk usage", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public List<FileStoreInfo> getDiskUsage() {
        return this.systemService.fileStores();
    }

    @McpTool(name = "list_processes",
            description = """
                    List running processes with their CPU share, resident memory, owner, start time and \
                    command line. Use this after get_system_metrics to attribute high load to a specific \
                    process, or with nameFilter to check whether a particular service is running and how \
                    much it consumes. CPU share follows the convention of top: it is a share of one core, so \
                    a process using four cores fully reports about 400.""",
            annotations = @McpTool.McpAnnotations(title = "List processes", readOnlyHint = true,
                    destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public List<ProcessInfo> listProcesses(
            @McpToolParam(required = false,
                    description = """
                            Case-insensitive substring matched against the executable name and the command \
                            line (e.g. "java", "postgres"). Omit to list every process.""") String nameFilter,

            @McpToolParam(required = false,
                    description = """
                            Sort order applied before the limit, so the limit keeps the interesting \
                            processes: CPU (default), MEMORY, PID, NAME or START_TIME.""") ProcessSortField sortBy,

            @McpToolParam(required = false,
                    description = "Maximum number of processes to return. Defaults to 20.") Integer limit) {

        return this.systemService.processes(nameFilter, sortBy, limit);
    }

}
