package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.capacity.internal.ProjectCapacityPlanService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

final class TenantScopedProjectCapacityPlans implements ProjectCapacityPlanPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectSubjectEligibilityPort eligibility;
 TenantScopedProjectCapacityPlans(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.eligibility=Objects.requireNonNull(eligibility);}
 private ProjectCapacityPlanPort service(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new ProjectCapacityPlanService(sources.require(actor,project.tenantId(),"capacity"),access,eligibility);}
 public Plan save(TrustedRequestContext a,ProjectRef p,SubjectRef person,LocalDate date,UUID request,long expected,BigDecimal hours,String note){return service(a,p).save(a,p,person,date,request,expected,hours,note);}
 public Page list(TrustedRequestContext a,ProjectRef p,LocalDate date){return service(a,p).list(a,p,date);}
 public Page history(TrustedRequestContext a,ProjectRef p,SubjectRef person,LocalDate date){return service(a,p).history(a,p,person,date);}
 public Plan mine(TrustedRequestContext a,ProjectRef p,LocalDate date){return service(a,p).mine(a,p,date);}
}
