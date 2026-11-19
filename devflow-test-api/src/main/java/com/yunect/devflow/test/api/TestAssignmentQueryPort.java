package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;
public interface TestAssignmentQueryPort { List<TestAssignment> myAssignments(TrustedRequestContext actor, ProjectRef project); TestAssignmentPage myAssignmentsPage(TrustedRequestContext actor, ProjectRef project, UUID after, int limit); }
