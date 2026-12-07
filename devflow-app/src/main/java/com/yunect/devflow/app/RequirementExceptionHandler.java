package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.requirement.internal.RequirementConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {RequirementController.class, OpenRequirementController.class, RequirementExcelImportController.class})
public final class RequirementExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class, TenantAccessDeniedException.class, SecurityException.class})
    ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler(com.yunect.devflow.requirement.internal.RequirementExcelValidationException.class)
    ResponseEntity<java.util.Map<String,java.util.List<String>>> invalidRows(com.yunect.devflow.requirement.internal.RequirementExcelValidationException error) { return ResponseEntity.unprocessableContent().body(java.util.Map.of("errors",error.errors())); }
    @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler(RequirementConflictException.class) ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
}
