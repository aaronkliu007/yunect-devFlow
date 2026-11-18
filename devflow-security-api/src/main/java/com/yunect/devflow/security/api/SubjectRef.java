package com.yunect.devflow.security.api;

import java.util.Objects;

public record SubjectRef(String issuer, String subject, boolean active) {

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
}

