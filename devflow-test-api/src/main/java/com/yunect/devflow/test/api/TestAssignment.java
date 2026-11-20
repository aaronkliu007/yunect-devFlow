package com.yunect.devflow.test.api;
import java.util.UUID;
import java.time.LocalDate;
public record TestAssignment(UUID id, UUID caseId, long caseVersion, String title, String assigneeIssuer, String assigneeSubject, LocalDate dueDate, String status, UUID executionId, String outcome, String blockReason) {
 public TestAssignment(UUID id, UUID caseId, long caseVersion, String title, String assigneeIssuer, String assigneeSubject, LocalDate dueDate, String status, UUID executionId, String outcome) { this(id,caseId,caseVersion,title,assigneeIssuer,assigneeSubject,dueDate,status,executionId,outcome,null); }
}
