package com.example.filemanmcp.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration of the system metrics collection, bound from {@code fileman.metrics.*}.
 *
 * <p>
 * Mutable for the same reasons as {@link LogsProperties}: partial binding and easy
 * construction in tests.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "fileman.metrics")
public class MetricsProperties {

    /**
     * CPU load is a rate, so it needs two tick samples. This is the pause between them and
     * therefore the minimum latency of every metrics/process call. Longer intervals give
     * smoother numbers, shorter ones give faster answers.
     */
    private Duration sampleInterval = Duration.ofMillis(500);

    /**
     * Hard upper bound on the number of processes a single listing may return.
     */
    private int maxProcesses = 200;

}
