package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A point-in-time snapshot of the host the agent runs on.
 *
 * @param timestamp     when the snapshot was taken, ISO-8601
 * @param hostname      host name as reported by the OS
 * @param osFamily      OS family, e.g. {@code Ubuntu} or {@code Windows}
 * @param osVersion     OS version string
 * @param uptimeSeconds seconds since boot
 * @param processCount  number of running processes
 * @param threadCount   number of running threads
 * @param cpu           CPU utilisation
 * @param memory        memory utilisation
 */
@Schema(description = "Point-in-time snapshot of host CPU, memory and OS state.")
public record SystemMetrics(@Schema(description = "Snapshot time, ISO-8601.",
        example = "2026-07-24T09:15:00Z") String timestamp,

                            @Schema(description = "Host name.", example = "app-prod-01") String hostname,

                            @Schema(description = "OS family.", example = "Ubuntu") String osFamily,

                            @Schema(description = "OS version.", example = "24.04 (Noble Numbat) build 6.8.0-40-generic") String osVersion,

                            @Schema(description = "Seconds since boot.", example = "864000") long uptimeSeconds,

                            @Schema(description = "Number of running processes.", example = "212") int processCount,

                            @Schema(description = "Number of running threads.", example = "1043") int threadCount,

                            @Schema(description = "CPU utilisation.") CpuMetrics cpu,

                            @Schema(description = "Memory utilisation.") MemoryMetrics memory) {
}
