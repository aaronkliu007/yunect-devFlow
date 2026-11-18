package com.yunect.devflow.project.internal;

public final class ProjectPermissionsConflictException extends RuntimeException {
    public ProjectPermissionsConflictException() { super("project member permissions have changed"); }
}
