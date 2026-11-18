package com.yunect.devflow.ai.internal;

public final class AiReviewConflictException extends RuntimeException {
    public AiReviewConflictException() { super("review version conflict or already confirmed"); }
}
