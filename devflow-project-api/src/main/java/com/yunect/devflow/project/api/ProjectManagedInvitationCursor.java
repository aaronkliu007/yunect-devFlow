package com.yunect.devflow.project.api;
import java.time.LocalDateTime;
import java.util.UUID;
public record ProjectManagedInvitationCursor(LocalDateTime createdAt,UUID id) {}
