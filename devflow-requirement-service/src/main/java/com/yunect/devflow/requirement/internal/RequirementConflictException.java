package com.yunect.devflow.requirement.internal;

public final class RequirementConflictException extends RuntimeException {
    public RequirementConflictException() { super("requirement identifier already in use"); }
}
