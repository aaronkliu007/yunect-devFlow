package com.yunect.devflow.app;
import com.yunect.devflow.personal.internal.WorkbenchPreferencesConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes=WorkbenchPreferencesController.class)
public final class WorkbenchPreferencesExceptionHandler {
 @ExceptionHandler({SecurityException.class,TenantAccessDeniedException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(WorkbenchPreferencesConflictException.class) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
