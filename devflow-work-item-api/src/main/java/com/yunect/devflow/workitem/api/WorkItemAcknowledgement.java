package com.yunect.devflow.workitem.api;
import java.time.Instant;
/** Null assignmentVersion and acknowledged indicate an unassigned or unverifiable assignment. */
public record WorkItemAcknowledgement(Long assignmentVersion,Boolean acknowledged,Instant acknowledgedAt,boolean canAcknowledge) {}
