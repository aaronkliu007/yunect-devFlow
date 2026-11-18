package com.yunect.devflow.project.internal;

public final class ProjectConflictException extends RuntimeException {
    public ProjectConflictException() { super("project identifier is already in use"); }
}
