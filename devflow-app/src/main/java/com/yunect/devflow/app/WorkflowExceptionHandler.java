package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.yunect.foundation.model.ModelCallException;
import com.yunect.devflow.ai.internal.AiReviewConflictException;
import com.yunect.devflow.ai.internal.AiRunConflictException;
import com.yunect.devflow.requirement.internal.RequirementConflictException;

@RestControllerAdvice(assignableTypes = AiWorkflowController.class)
@ConditionalOnProperty(prefix = "devflow.api", name = "enabled", havingValue = "true")
public final class WorkflowExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class, TenantAccessDeniedException.class, SecurityException.class})
    ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler(ModelCallException.class)
    ResponseEntity<Void> modelUnavailable() { return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build(); }
    @ExceptionHandler({AiReviewConflictException.class, AiRunConflictException.class, RequirementConflictException.class})
    ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
}
