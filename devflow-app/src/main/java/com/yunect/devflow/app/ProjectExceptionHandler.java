package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.internal.ProjectConflictException;
import com.yunect.devflow.project.internal.ProjectPermissionsConflictException;
import com.yunect.devflow.personal.api.DeferredWorkConflictException;
import com.yunect.devflow.personal.api.PersonalWorkOrderConflictException;
import com.yunect.devflow.personal.api.PersonalSavedViewsConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {ProjectController.class, OpenDirectoryController.class, ProjectMilestoneController.class, ProjectHierarchyController.class, ProjectMemberCandidateController.class, MyTenantController.class, LocalTenantMemberController.class, RecentProjectsController.class, DeferredWorkController.class, PersonalWorkOrderController.class, PersonalSavedViewsController.class, PersonalSearchController.class, PersonalPortfolioController.class, PersonalPortfolioBatchController.class})
public final class ProjectExceptionHandler {
    @ExceptionHandler({ProjectAccessDeniedException.class, TenantAccessDeniedException.class, SecurityException.class})
    ResponseEntity<Void> denied() { return ResponseEntity.status(HttpStatus.FORBIDDEN).build(); }
    @ExceptionHandler({IllegalArgumentException.class, org.yunect.foundation.security.WeakCredentialException.class})
    ResponseEntity<Void> invalid() { return ResponseEntity.badRequest().build(); }
    @ExceptionHandler({ProjectConflictException.class, ProjectPermissionsConflictException.class, DeferredWorkConflictException.class, PersonalWorkOrderConflictException.class, PersonalSavedViewsConflictException.class, com.yunect.devflow.project.api.ProjectIterationConflictException.class, com.yunect.devflow.project.api.ProjectHierarchyConflictException.class})
    ResponseEntity<Void> conflict() { return ResponseEntity.status(HttpStatus.CONFLICT).build(); }
}
