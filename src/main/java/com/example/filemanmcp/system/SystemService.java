package com.example.filemanmcp.system;

import com.example.filemanmcp.config.MetricsProperties;
import com.example.filemanmcp.system.model.*;
import org.springframework.stereotype.Service;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.VirtualMemory;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Host metrics and process listings, backed by OSHI.
 *
 * <p>
 * CPU utilisation is a rate, not a gauge: the kernel exposes cumulative tick counters, so
 * a percentage only exists relative to an earlier reading. Both operations therefore take
 * two samples separated by {@code fileman.metrics.sample-interval} and report the delta.
 * That interval is the floor on the latency of these calls, and it is the reason the
 * agent is a poor fit for high-frequency polling — it is built for a human or an LLM
 * asking a question, not for a scrape loop.
 */
@Service
public class SystemService {

    private static final int COMMAND_LINE_LIMIT = 512;

    private final SystemInfo systemInfo;

    private final MetricsProperties properties;

    public SystemService(SystemInfo systemInfo, MetricsProperties properties) {
        this.systemInfo = systemInfo;
        this.properties = properties;
    }

    private static boolean matches(ProcessInfo process, String needle) {
        return needle == null || process.name().toLowerCase(Locale.ROOT).contains(needle)
                || process.commandLine().toLowerCase(Locale.ROOT).contains(needle);
    }

    private static Comparator<ProcessInfo> comparator(ProcessSortField sort) {
        return switch (sort) {
            case CPU -> Comparator.comparingDouble(ProcessInfo::cpuPercent).reversed();
            case MEMORY -> Comparator.comparingLong(ProcessInfo::residentMemoryBytes).reversed();
            case PID -> Comparator.comparingInt(ProcessInfo::pid);
            case NAME -> Comparator.comparing(ProcessInfo::name, String.CASE_INSENSITIVE_ORDER);
            case START_TIME -> Comparator.comparingLong(ProcessInfo::startTimeEpochMillis).reversed();
        };
    }

    private static double percentage(long part, long whole) {
        return (whole <= 0) ? 0.0 : round(part * 100.0 / whole);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static int clamp(Integer value, int fallback, int min, int max) {
        int effective = (value == null) ? fallback : value;
        return Math.max(min, Math.min(max, effective));
    }

    /**
     * Takes a CPU and memory snapshot of the host.
     */
    public SystemMetrics metrics() {
        HardwareAbstractionLayer hardware = this.systemInfo.getHardware();
        OperatingSystem operatingSystem = this.systemInfo.getOperatingSystem();
        CentralProcessor processor = hardware.getProcessor();

        long[] previousTicks = processor.getSystemCpuLoadTicks();
        long[][] previousPerCoreTicks = processor.getProcessorCpuLoadTicks();
        sleepForSamplingInterval();
        double usage = processor.getSystemCpuLoadBetweenTicks(previousTicks) * 100.0;
        List<Double> perCore = Arrays.stream(processor.getProcessorCpuLoadBetweenTicks(previousPerCoreTicks))
                .map((value) -> round(value * 100.0))
                .boxed()
                .toList();
        double[] loadAverage = processor.getSystemLoadAverage(3);

        CpuMetrics cpu = new CpuMetrics(processor.getProcessorIdentifier().getName(),
                processor.getPhysicalProcessorCount(), processor.getLogicalProcessorCount(), round(usage), perCore,
                round(loadAverage[0]), round(loadAverage[1]), round(loadAverage[2]));

        GlobalMemory memory = hardware.getMemory();
        VirtualMemory virtualMemory = memory.getVirtualMemory();
        long total = memory.getTotal();
        long available = memory.getAvailable();
        long swapTotal = virtualMemory.getSwapTotal();
        long swapUsed = virtualMemory.getSwapUsed();
        MemoryMetrics memoryMetrics = new MemoryMetrics(total, available, total - available,
                percentage(total - available, total), swapTotal, swapUsed, percentage(swapUsed, swapTotal));

        return new SystemMetrics(Instant.now().toString(), operatingSystem.getNetworkParams().getHostName(),
                operatingSystem.getFamily(), operatingSystem.getVersionInfo().toString(),
                operatingSystem.getSystemUptime(), operatingSystem.getProcessCount(),
                operatingSystem.getThreadCount(), cpu, memoryMetrics);
    }

    /**
     * Lists running processes.
     *
     * @param nameFilter case-insensitive substring matched against the executable name and
     *                   the command line; null or blank returns everything
     * @param sortBy     ordering applied before the limit; defaults to
     *                   {@link ProcessSortField#CPU}
     * @param limit      maximum number of processes; clamped to
     *                   {@code fileman.metrics.max-processes}
     */
    public List<ProcessInfo> processes(String nameFilter, ProcessSortField sortBy, Integer limit) {
        OperatingSystem operatingSystem = this.systemInfo.getOperatingSystem();
        Map<Integer, OSProcess> previous = operatingSystem.getProcesses()
                .stream()
                .collect(Collectors.toMap(OSProcess::getProcessID, Function.identity(), (first, second) -> first));
        sleepForSamplingInterval();

        String needle = (nameFilter == null || nameFilter.isBlank()) ? null
                : nameFilter.toLowerCase(Locale.ROOT);
        ProcessSortField sort = (sortBy == null) ? ProcessSortField.CPU : sortBy;
        int max = clamp(limit, 20, 1, this.properties.getMaxProcesses());

        return operatingSystem.getProcesses()
                .stream()
                .map((process) -> toProcessInfo(process, previous.get(process.getProcessID())))
                .filter((process) -> matches(process, needle))
                .sorted(comparator(sort))
                .limit(max)
                .toList();
    }

    private ProcessInfo toProcessInfo(OSProcess process, OSProcess previous) {
        // A process that did not exist at the first sample has no delta; its lifetime
        // average is the only honest number available.
        double cpu = (previous != null) ? process.getProcessCpuLoadBetweenTicks(previous) * 100.0
                : process.getProcessCpuLoadCumulative() * 100.0;
        String commandLine = (process.getCommandLine() == null) ? "" : process.getCommandLine();
        if (commandLine.length() > COMMAND_LINE_LIMIT) {
            commandLine = commandLine.substring(0, COMMAND_LINE_LIMIT) + "...";
        }
        long startTime = process.getStartTime();
        return new ProcessInfo(process.getProcessID(), process.getParentProcessID(), process.getName(),
                process.getUser(), process.getState().name(), round(cpu), process.getResidentMemory(),
                process.getVirtualSize(), process.getThreadCount(), startTime,
                Instant.ofEpochMilli(startTime).toString(), process.getUpTime() / 1000, commandLine);
    }

    private void sleepForSamplingInterval() {
        try {
            Thread.sleep(this.properties.getSampleInterval().toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

}
