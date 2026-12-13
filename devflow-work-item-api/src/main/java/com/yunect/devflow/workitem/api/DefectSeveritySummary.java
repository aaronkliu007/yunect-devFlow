package com.yunect.devflow.workitem.api;

/** Counts by the current severity and workflow status; UNKNOWN values are kept separate. */
public record DefectSeveritySummary(String severity, long open, long done, long unknownStatus) {}
