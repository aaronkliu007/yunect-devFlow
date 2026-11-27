package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.internal.RequirementConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={PendingBaselineChangeController.class,RequirementMilestoneController.class,RequirementMilestoneReferencesController.class,RequirementTargetVersionController.class,RequirementIterationController.class,RequirementIterationReferencesController.class,RequirementVersionReferencesController.class,RequirementLifecycleController.class,RequirementLifecycleBatchController.class,RequirementStatusActivityController.class,RequirementCriteriaController.class,RequirementAcceptanceOwnerController.class})
public final class RequirementTargetVersionExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler({RequirementConflictException.class,ProjectReleaseVersionConflictException.class,ProjectIterationConflictException.class}) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
