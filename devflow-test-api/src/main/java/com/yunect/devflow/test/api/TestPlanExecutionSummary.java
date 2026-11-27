package com.yunect.devflow.test.api;

/** Counts assignment records, including cancelled handoffs; blocked is part of pending. */
public record TestPlanExecutionSummary(long total, long pending, long blocked, long passed, long failed, long skipped, long cancelled, long unknown) {}
