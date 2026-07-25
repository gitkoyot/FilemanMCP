package com.example.filemanmcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration of the system metrics collection, bound from {@code fileman.metrics.*}.
 */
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

    public Duration getSampleInterval() {
        return this.sampleInterval;
    }

    public void setSampleInterval(Duration sampleInterval) {
        this.sampleInterval = sampleInterval;
    }

    public int getMaxProcesses() {
        return this.maxProcesses;
    }

    public void setMaxProcesses(int maxProcesses) {
        this.maxProcesses = maxProcesses;
    }

}
