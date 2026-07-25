package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * CPU utilisation, measured over the configured sampling interval.
 *
 * @param model               human-readable processor name
 * @param physicalCores       number of physical cores
 * @param logicalCores        number of logical processors (cores × threads)
 * @param usagePercent        total CPU usage across all cores, 0–100
 * @param perCoreUsagePercent usage of each logical processor, 0–100
 * @param loadAverage1m       1-minute run-queue load average, or -1 where unsupported (Windows)
 * @param loadAverage5m       5-minute load average, or -1 where unsupported
 * @param loadAverage15m      15-minute load average, or -1 where unsupported
 */
@Schema(description = "CPU utilisation sampled over fileman.metrics.sample-interval.")
public record CpuMetrics(@Schema(description = "Processor model name.",
        example = "Intel(R) Xeon(R) Platinum 8375C CPU @ 2.90GHz") String model,

                         @Schema(description = "Physical core count.", example = "4") int physicalCores,

                         @Schema(description = "Logical processor count.", example = "8") int logicalCores,

                         @Schema(description = "Total CPU usage across all cores, 0-100.", example = "37.42") double usagePercent,

                         @Schema(description = "Per-logical-processor usage, 0-100.") List<Double> perCoreUsagePercent,

                         @Schema(description = "1-minute load average; -1 when the OS does not report it.",
                                 example = "0.84") double loadAverage1m,

                         @Schema(description = "5-minute load average; -1 when unsupported.", example = "0.61") double loadAverage5m,

                         @Schema(description = "15-minute load average; -1 when unsupported.",
                                 example = "0.55") double loadAverage15m) {
}
