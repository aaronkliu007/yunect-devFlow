package com.yunect.devflow.personal.api;

import com.yunect.devflow.security.api.SubjectRef;
import java.util.List;

public interface RecentProjectsPort {
    record ProjectKey(String tenant, String project) {}
    List<ProjectKey> list(SubjectRef subject);
    void visit(SubjectRef subject, String tenant, String project);
    void remove(SubjectRef subject, String tenant, String project);
}
