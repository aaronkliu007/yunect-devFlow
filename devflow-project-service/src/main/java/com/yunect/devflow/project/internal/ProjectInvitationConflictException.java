package com.yunect.devflow.project.internal;

public final class ProjectInvitationConflictException extends RuntimeException {
    public ProjectInvitationConflictException() { super("invitation conflicts with an existing request"); }
}
