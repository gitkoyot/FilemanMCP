package com.example.filemanmcp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import oshi.SystemInfo;

/**
 * OSHI wiring.
 *
 * <p>
 * {@link SystemInfo} caches native handles and is thread-safe, so a single shared
 * instance is both correct and considerably cheaper than creating one per request.
 */
@Configuration(proxyBeanMethods = false)
public class OshiConfig {

    @Bean
    public SystemInfo systemInfo() {
        return new SystemInfo();
    }

}
