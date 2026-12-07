package com.yunect.devflow.project.api;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface ProjectReleaseVersionReadPort {
 ProjectReleaseVersion get(TrustedRequestContext actor,ProjectRef project,UUID id);
 default <T> T withLockedVersion(TrustedRequestContext actor,ProjectRef project,UUID id,java.util.function.Supplier<T> action) { throw new UnsupportedOperationException("version locking unavailable"); }
}
