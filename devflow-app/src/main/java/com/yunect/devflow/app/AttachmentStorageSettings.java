package com.yunect.devflow.app;

import java.nio.file.Path;
import java.util.Objects;
import org.springframework.core.env.Environment;

/**
 * Attachment storage settings shared by the shared-database and tenant-module assemblies.
 *
 * <p>Single place for parsing and validating {@code devflow.attachments.*}; previously the same
 * validation was duplicated in six beans/adapters.
 */
record AttachmentStorageSettings(Path root, long maxBytes) {
    static final String ROOT_PROPERTY = "devflow.attachments.local-root";
    static final String MAX_BYTES_PROPERTY = "devflow.attachments.max-bytes";
    static final long DEFAULT_MAX_BYTES = 10_485_760L;

    AttachmentStorageSettings {
        Objects.requireNonNull(root);
    }

    static AttachmentStorageSettings from(Environment environment) {
        String configured = environment.getRequiredProperty(ROOT_PROPERTY);
        if (configured.isBlank() || !Path.of(configured).isAbsolute()) {
            throw new IllegalStateException("attachment storage root must be an absolute path");
        }
        long maxBytes = environment.getProperty(MAX_BYTES_PROPERTY, Long.class, DEFAULT_MAX_BYTES);
        return new AttachmentStorageSettings(Path.of(configured), maxBytes);
    }
}
