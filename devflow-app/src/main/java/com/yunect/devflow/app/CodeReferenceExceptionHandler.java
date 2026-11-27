package com.yunect.devflow.app;
import com.yunect.devflow.code.internal.CodeReferenceConflictException;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={CodeReferenceController.class,ProjectRepositoryController.class,ProjectCodeReferenceController.class,GitLabBindingController.class,GitLabAutoLinkReadinessController.class,BusinessCodeLinksController.class})
public final class CodeReferenceExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(CodeReferenceConflictException.class) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
