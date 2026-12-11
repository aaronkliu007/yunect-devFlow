package com.yunect.devflow.app;

import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Validates the control connection used by offline local-account and tenant commands. */
final class LocalCommandDataSource {
    private LocalCommandDataSource() { }

    static DriverManagerDataSource from(Environment configuration) {
        var mode=configuration.getProperty("devflow.data-isolation.mode", "shared");
        if (!"shared".equals(mode) && !"tenant-module".equals(mode))
            throw new IllegalStateException("unsupported database mode");
        var url=required(configuration,"spring.datasource.url");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        return new DriverManagerDataSource(url,required(configuration,"spring.datasource.username"),required(configuration,"spring.datasource.password"));
    }

    private static String required(Environment configuration,String key) {
        var value=configuration.getProperty(key);
        if (value==null || value.isBlank()) throw new IllegalArgumentException(key+" is required");
        return value;
    }
}
