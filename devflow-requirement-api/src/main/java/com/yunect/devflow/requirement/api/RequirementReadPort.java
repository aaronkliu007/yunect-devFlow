package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;

public interface RequirementReadPort {
    RequirementVersion getVersion(TrustedRequestContext context, ProjectRef project, UUID id, long version);
    RequirementPage searchPage(TrustedRequestContext context, ProjectRef project, String after, int limit, String keyword);
    RequirementVersion getCurrent(TrustedRequestContext context, ProjectRef project, UUID id);
    default long publicNumber(TrustedRequestContext context, ProjectRef project, UUID id) { throw new UnsupportedOperationException("requirement number unavailable"); }
    default java.util.Map<UUID,Long> publicNumbers(TrustedRequestContext context,ProjectRef project,java.util.List<UUID> ids){throw new UnsupportedOperationException("requirement numbers unavailable");}
    default UUID findByPublicNumber(TrustedRequestContext context, ProjectRef project, long number) { throw new UnsupportedOperationException("requirement number unavailable"); }
}
