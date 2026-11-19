package com.yunect.devflow.test.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
public interface TestAssignmentQueryPort { List<TestAssignment> myAssignments(TrustedRequestContext actor, ProjectRef project); }
