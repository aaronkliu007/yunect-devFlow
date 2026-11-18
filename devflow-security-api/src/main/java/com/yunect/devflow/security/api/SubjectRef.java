package com.yunect.devflow.security.api;

import org.yunect.foundation.kernel.security.PrincipalContext;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record SubjectRef(String issuer, String subject, boolean active) implements PrincipalContext {

    public SubjectRef {
        issuer = requireText(issuer, "issuer");
        subject = requireText(subject, "subject");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    @Override
    public String id() {
        return issuer + "|" + subject;
    }

    @Override
    public Set<String> authorities() {
        return Set.of();
    }

    @Override
    public Map<String, Object> attributes() {
        return Map.of(
                "issuer", issuer,
                "subject", subject,
                "active", active);
    }
}

