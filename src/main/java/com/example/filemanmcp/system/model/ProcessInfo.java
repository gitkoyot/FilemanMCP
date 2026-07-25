package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One running process.
 *
 * <p>
 * {@code cpuPercent} follows the convention of {@code top}: it is the share of a single
 * core, so a process saturating four cores reports roughly 400. It is measured over the
 * configured sampling interval; for a process that appeared during that interval, the
 * value falls back to its lifetime average.
 *
 * @param pid                  process id
 * @param parentPid            parent process id
 * @param name                 executable name
 * @param user                 owning user
 * @param state                process state, e.g. {@code RUNNING}, {@code SLEEPING}, {@code ZOMBIE}
 * @param cpuPercent           CPU share, {@code top}-style; may exceed 100 on multi-core hosts
 * @param residentMemoryBytes  resident set size, matching {@code ps} and {@code top}
 * @param virtualMemoryBytes   virtual size
 * @param threadCount          number of threads
 * @param startTimeEpochMillis process start time as epoch milliseconds
 * @param startTime            process start time, ISO-8601
 * @param upTimeSeconds        seconds since the process started
 * @param commandLine          full command line, truncated when very long
 */
@Schema(description = "A single running process.")
public record ProcessInfo(@Schema(description = "Process id.", example = "4711") int pid,

                          @Schema(description = "Parent process id.", example = "1") int parentPid,

                          @Schema(description = "Executable name.", example = "java") String name,

                          @Schema(description = "Owning user.", example = "appuser") String user,

                          @Schema(description = "Process state.", example = "RUNNING") String state,

                          @Schema(description = "CPU share, top-style; may exceed 100 on multi-core hosts.",
                                  example = "180.5") double cpuPercent,

                          @Schema(description = "Resident set size in bytes.", example = "2147483648") long residentMemoryBytes,

                          @Schema(description = "Virtual memory size in bytes.", example = "8589934592") long virtualMemoryBytes,

                          @Schema(description = "Thread count.", example = "64") int threadCount,

                          @Schema(description = "Start time as epoch milliseconds.", example = "1753200000000") long startTimeEpochMillis,

                          @Schema(description = "Start time, ISO-8601.", example = "2026-07-23T09:20:00Z") String startTime,

                          @Schema(description = "Seconds since the process started.", example = "86400") long upTimeSeconds,

                          @Schema(description = "Command line, truncated when very long.") String commandLine) {
}
