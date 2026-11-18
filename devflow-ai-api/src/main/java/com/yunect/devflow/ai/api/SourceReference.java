package com.yunect.devflow.ai.api;

public record SourceReference(String type, String id, String version) {
    public SourceReference {
        if (type == null || type.isBlank() || id == null || id.isBlank() || version == null || version.isBlank()) {
            throw new IllegalArgumentException("source type, id and version are required");
        }
    }
}
