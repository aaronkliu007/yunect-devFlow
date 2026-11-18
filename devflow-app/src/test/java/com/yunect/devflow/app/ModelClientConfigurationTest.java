package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class ModelClientConfigurationTest {
    @Test void timeoutCannotExceedTheSafeRecoveryWindow() {
        var env = new MockEnvironment().withProperty("devflow.model.endpoint", "https://model.example.test/chat/completions")
                .withProperty("devflow.model.name", "test").withProperty("devflow.model.timeout-seconds", "601");
        assertThrows(IllegalArgumentException.class, () -> new ModelClientConfiguration().configuredTextModel(env));
    }
}
