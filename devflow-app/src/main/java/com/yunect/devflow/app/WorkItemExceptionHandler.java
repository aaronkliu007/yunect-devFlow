package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.workitem.api.WorkItemOperationConflictException;
import com.yunect.devflow.time.internal.TimeEntryConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {WorkItemController.class, WorkItemCustomFieldsController.class, OpenWorkItemController.class, WorkItemDiscussionAccessController.class, WorkItemRequirementLinkController.class, RequirementWorkItemsController.class, ManualDecompositionController.class, TimeEntryController.class, PersonalTimeController.class, TimePeriodLockController.class, TimeApprovalController.class, TimeApprovalQueueController.class})
public final class WorkItemExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class, TenantAccessDeniedException.class, SecurityException.class})
    ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler({WorkItemOperationConflictException.class, RequirementVersionChangedException.class, TimeEntryConflictException.class, com.yunect.devflow.time.api.TimeApprovalLockedException.class})
    ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
    @ExceptionHandler(com.yunect.devflow.time.api.TimePeriodLockedException.class)
    ResponseEntity<Void> locked() { return ResponseEntity.status(HttpStatus.LOCKED).build(); }
}
