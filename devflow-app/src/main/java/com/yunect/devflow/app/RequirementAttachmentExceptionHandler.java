package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.file.FileValidationException;
@RestControllerAdvice(assignableTypes={RequirementAttachmentController.class,TestExecutionEvidenceController.class,WorkItemAttachmentController.class})
public final class RequirementAttachmentExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler({IllegalArgumentException.class,FileValidationException.class}) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler({com.yunect.devflow.attachment.internal.AttachmentConflictException.class,com.yunect.devflow.test.internal.TestManagementConflictException.class}) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
