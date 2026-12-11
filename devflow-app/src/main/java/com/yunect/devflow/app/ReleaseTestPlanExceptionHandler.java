package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectReleaseVersionConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.test.internal.TestManagementConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes=ReleaseTestPlanController.class)
public final class ReleaseTestPlanExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class})
    ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler({ProjectReleaseVersionConflictException.class,TestManagementConflictException.class})
    ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
}
