package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Physical and swap memory usage.
 *
 * <p>
 * {@code availableBytes} is the memory the OS considers reclaimable, not
 * {@code total - used} of process resident sets; on Linux this matches the
 * {@code available} column of {@code free}, which is the number worth alerting on.
 *
 * @param totalBytes      installed physical memory
 * @param availableBytes  memory available to new allocations without swapping
 * @param usedBytes       {@code totalBytes - availableBytes}
 * @param usedPercent     used share of physical memory, 0–100
 * @param swapTotalBytes  total swap space, 0 when swap is disabled
 * @param swapUsedBytes   used swap space
 * @param swapUsedPercent used share of swap, 0–100, or 0 when swap is disabled
 */
@Schema(description = "Physical and swap memory usage.")
public record MemoryMetrics(@Schema(description = "Installed physical memory in bytes.",
        example = "16777216000") long totalBytes,

                            @Schema(description = "Memory available without swapping, in bytes.",
                                    example = "8388608000") long availableBytes,

                            @Schema(description = "Used physical memory in bytes (total - available).",
                                    example = "8388608000") long usedBytes,

                            @Schema(description = "Used share of physical memory, 0-100.", example = "50.0") double usedPercent,

                            @Schema(description = "Total swap in bytes; 0 when swap is disabled.",
                                    example = "2147483648") long swapTotalBytes,

                            @Schema(description = "Used swap in bytes.", example = "0") long swapUsedBytes,

                            @Schema(description = "Used share of swap, 0-100.", example = "0.0") double swapUsedPercent) {
}
