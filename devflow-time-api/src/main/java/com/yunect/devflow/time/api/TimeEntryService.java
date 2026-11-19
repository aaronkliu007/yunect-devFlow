package com.yunect.devflow.time.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

public interface TimeEntryService {
    TimeEntryView record(TrustedRequestContext context, ProjectRef project, TimeEntryCommand command);
    List<TimeEntryView> mine(TrustedRequestContext context, ProjectRef project);
}
