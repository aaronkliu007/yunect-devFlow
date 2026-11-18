package com.yunect.devflow.ai.api;

import java.util.Objects;

public record SourceContent(SourceReference reference, String title, String content) {
    public SourceContent {
        Objects.requireNonNull(reference);
        Objects.requireNonNull(title);
        Objects.requireNonNull(content);
    }
}
