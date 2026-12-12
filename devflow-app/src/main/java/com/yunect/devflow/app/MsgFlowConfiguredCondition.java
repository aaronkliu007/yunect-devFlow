package com.yunect.devflow.app;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Validates only configuration; no external connection is made during startup. */
final class MsgFlowConfiguredCondition implements Condition {
    @Override public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) { return usable(context.getEnvironment()); }
    static boolean usable(Environment env) {
        if (!"true".equalsIgnoreCase(env.getProperty("devflow.msgflow.open-api.enabled", "false"))) return false;
        if (!env.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                || !env.getProperty("devflow.project.api.enabled", Boolean.class, false)
                || !env.getProperty("devflow.modules.work-item.enabled", Boolean.class, true)) return false;
        try {
            var config = new MsgFlowDiscussionConfiguration();
            try (var network = config.msgFlowNetwork(env)) { config.msgFlowDiscussionClient(env, network); }
            return true;
        } catch (RuntimeException | java.io.IOException invalid) {
            return false;
        }
    }
}
