package com.example.filemanmcp.system;

import com.example.filemanmcp.system.model.FileStoreInfo;
import com.example.filemanmcp.system.model.ProcessInfo;
import com.example.filemanmcp.system.model.ProcessSortField;
import com.example.filemanmcp.system.model.SystemMetrics;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST mirror of the system MCP tools. Delegates to {@link SystemService} and adds no
 * behaviour of its own.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/system")
@Tag(name = "System", description = "CPU, memory and process information for the host. Mirrors the MCP system tools.")
public class SystemController {

    private final SystemService systemService;

    @GetMapping("/metrics")
    @Operation(summary = "Current CPU and memory usage",
            description = """
                    Returns CPU utilisation (total, per core, load averages), memory and swap usage, OS \
                    version, uptime and process/thread counts. CPU is sampled over \
                    `fileman.metrics.sample-interval`, so the call blocks for that long. Equivalent to the \
                    `get_system_metrics` MCP tool.""")
    @ApiResponse(responseCode = "200", description = "A point-in-time snapshot of the host.")
    public SystemMetrics metrics() {
        return this.systemService.metrics();
    }

    @GetMapping("/disk")
    @Operation(summary = "Free and used space per file system",
            description = """
                    Returns space and inode usage for every mounted file system, fullest first. Needs no \
                    sampling, so unlike `/metrics` it returns immediately. `usableBytes` is what an \
                    unprivileged process can write and is smaller than the free space because of reserved \
                    blocks; `inodeUsedPercent` matters because a file system with free space but no free \
                    inodes fails writes exactly like a full one. Equivalent to the `get_disk_usage` MCP \
                    tool.""")
    @ApiResponse(responseCode = "200", description = "Mounted file systems, fullest first.")
    public List<FileStoreInfo> disk() {
        return this.systemService.fileStores();
    }

    @GetMapping("/processes")
    @Operation(summary = "List running processes",
            description = """
                    Returns running processes with CPU share, resident memory, owner, start time and command \
                    line. CPU share follows the convention of `top`: a share of one core, so it may exceed \
                    100. Sampled over `fileman.metrics.sample-interval`. Equivalent to the `list_processes` \
                    MCP tool.""")
    @ApiResponse(responseCode = "200", description = "Processes, sorted and limited as requested.")
    public List<ProcessInfo> processes(
            @Parameter(description = "Case-insensitive substring matched against executable name and command line.",
                    example = "java") @RequestParam(required = false) String nameFilter,

            @Parameter(description = "Sort order applied before the limit.",
                    example = "CPU") @RequestParam(required = false) ProcessSortField sortBy,

            @Parameter(description = "Maximum number of processes; capped by `fileman.metrics.max-processes`.",
                    example = "20") @RequestParam(required = false) Integer limit) {

        return this.systemService.processes(nameFilter, sortBy, limit);
    }

}
