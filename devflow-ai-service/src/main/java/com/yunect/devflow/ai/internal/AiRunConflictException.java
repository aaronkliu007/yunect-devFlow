package com.yunect.devflow.ai.internal;

public final class AiRunConflictException extends RuntimeException {
    public AiRunConflictException() { super("run identifier already in use"); }
}
