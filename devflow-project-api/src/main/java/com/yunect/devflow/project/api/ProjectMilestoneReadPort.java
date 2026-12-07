package com.yunect.devflow.project.api;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface ProjectMilestoneReadPort {
 ProjectMilestone get(TrustedRequestContext actor,ProjectRef project,UUID id);
 default <T> T withLockedMilestone(TrustedRequestContext actor,ProjectRef project,UUID id,java.util.function.Supplier<T> action) { throw new UnsupportedOperationException("milestone locking unavailable"); }
}
