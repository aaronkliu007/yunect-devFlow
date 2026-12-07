package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.release.api.ReleaseReviewPort;
import com.yunect.devflow.release.internal.JdbcReleaseReviews;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;

/** Routes release data only after matching project tenant to the trusted context. */
final class TenantScopedReleaseReviews implements ReleaseReviewPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectReleaseVersionReadPort versions;
 TenantScopedReleaseReviews(TenantModuleDataSources sources,ProjectAccessPort access,ProjectReleaseVersionReadPort versions){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.versions=Objects.requireNonNull(versions);}
 private ReleaseReviewPort delegate(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return new JdbcReleaseReviews(sources.require(a,p.tenantId(),"release"),access,versions);}
 @Override public Review record(TrustedRequestContext a,ProjectRef p,UUID version,long revision,UUID request,String outcome,String rationale,String evidence){return delegate(a,p).record(a,p,version,revision,request,outcome,rationale,evidence);}
 @Override public Page list(TrustedRequestContext a,ProjectRef p,UUID version,Long before,int limit){return delegate(a,p).list(a,p,version,before,limit);}
}
