package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.test.internal.TestManagementConflictException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={TestManagementController.class,TestExecutionDefectLinkController.class,DefectTestExecutionsController.class,RequirementTestCasesController.class,OpenTestCaseController.class})
public final class TestManagementExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler(TestManagementConflictException.class) ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
}
