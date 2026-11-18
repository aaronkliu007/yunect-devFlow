package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.SubjectRef;

/** Project-scoped access only; never grants tenant-wide membership. */
public interface ProjectGuestAccessPort {
    boolean allows(SubjectRef subject, ProjectRef project, ProjectAction action);
}
