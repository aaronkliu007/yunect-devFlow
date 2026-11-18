package com.yunect.devflow.app;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.yunect.foundation.model.ChatCompletionClient;
import org.yunect.foundation.model.TextModel;

/** All endpoint settings are supplied by the server operator, never by API clients. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "devflow.model", name = "enabled", havingValue = "true")
public class ModelClientConfiguration {
    @Bean
    @ConditionalOnMissingBean(TextModel.class)
    TextModel configuredTextModel(Environment environment) {
        URI endpoint = URI.create(environment.getRequiredProperty("devflow.model.endpoint"));
        String model = environment.getRequiredProperty("devflow.model.name");
        long timeoutSeconds = environment.getProperty("devflow.model.timeout-seconds", Long.class, 60L);
        if (timeoutSeconds < 1 || timeoutSeconds > 600) throw new IllegalArgumentException("model timeout must be between 1 and 600 seconds");
        boolean allowHttp = environment.getProperty("devflow.model.allow-http", Boolean.class, false);
        return new ChatCompletionClient(endpoint, model, () -> environment.getProperty("DEVFLOW_MODEL_API_KEY"), Duration.ofSeconds(timeoutSeconds), allowHttp);
    }
}
