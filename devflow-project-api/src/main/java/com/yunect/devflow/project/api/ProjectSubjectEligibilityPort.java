package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.SubjectRef;

/** Evaluates whether a target identity currently has access; it does not authenticate that identity. */
public interface ProjectSubjectEligibilityPort {
    boolean canView(SubjectRef subject, ProjectRef project);
    default boolean canPerform(SubjectRef subject, ProjectRef project, ProjectAction action) { return false; }
}
