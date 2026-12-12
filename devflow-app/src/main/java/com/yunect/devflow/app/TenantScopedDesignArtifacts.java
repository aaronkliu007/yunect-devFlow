package com.yunect.devflow.app;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.*;
import java.util.*;

final class TenantScopedDesignArtifacts implements DesignArtifactPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final RequirementReadPort requirements;private final ProjectSubjectEligibilityPort eligibility;
 TenantScopedDesignArtifacts(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,ProjectSubjectEligibilityPort eligibility){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.eligibility=Objects.requireNonNull(eligibility);}
 private DesignArtifactPort service(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return new DesignArtifactService(sources.require(a,p.tenantId(),"design-artifact"),access,requirements::getVersion,eligibility);}
 public DesignArtifactVersion create(TrustedRequestContext a,ProjectRef p,UUID id,UUID r,long v,String t,String u,String n){return service(a,p).create(a,p,id,r,v,t,u,n);}
 public DesignArtifactVersion revise(TrustedRequestContext a,ProjectRef p,UUID id,long previous,UUID r,long v,String t,String u,String n){return service(a,p).revise(a,p,id,previous,r,v,t,u,n);}
 public DesignArtifactVersion get(TrustedRequestContext a,ProjectRef p,UUID id,long v){return service(a,p).get(a,p,id,v);}
 public DesignArtifactPage forRequirement(TrustedRequestContext a,ProjectRef p,UUID r,UUID after,int limit){return service(a,p).forRequirement(a,p,r,after,limit);}
 public DesignArtifactHistoryPage history(TrustedRequestContext a,ProjectRef p,UUID id,Long before,int limit){return service(a,p).history(a,p,id,before,limit);}
 public Map<UUID,Long> publicNumbers(TrustedRequestContext a,ProjectRef p,List<UUID> ids){return service(a,p).publicNumbers(a,p,ids);}
 public long publicNumber(TrustedRequestContext a,ProjectRef p,UUID id){return service(a,p).publicNumber(a,p,id);}
 public UUID findByPublicNumber(TrustedRequestContext a,ProjectRef p,long number){return service(a,p).findByPublicNumber(a,p,number);}
 public Hit findCurrent(TrustedRequestContext a,ProjectRef p,UUID id){return service(a,p).findCurrent(a,p,id);}
 public Page searchArtifacts(TrustedRequestContext a,ProjectRef p,UUID after,int limit,String q){return service(a,p).searchArtifacts(a,p,after,limit,q);}
 public DesignReview requestReview(TrustedRequestContext a,ProjectRef p,UUID artifact,UUID id,long v,SubjectRef r){return service(a,p).requestReview(a,p,artifact,id,v,r);}
 public DesignReviewPage myReviews(TrustedRequestContext a,ProjectRef p,UUID after,int limit){return service(a,p).myReviews(a,p,after,limit);}
 public Map<UUID,DesignReviewDisposition> myReviewDispositions(TrustedRequestContext a,ProjectRef p,List<UUID> ids){return service(a,p).myReviewDispositions(a,p,ids);}
 public DesignReviewDisposition setMyReviewDisposition(TrustedRequestContext a,ProjectRef p,UUID id,long revision,boolean handled,UUID request){return service(a,p).setMyReviewDisposition(a,p,id,revision,handled,request);}
 public DesignReviewPage myRequestedReviewResults(TrustedRequestContext a,ProjectRef p,UUID after,int limit){return service(a,p).myRequestedReviewResults(a,p,after,limit);}
 public DesignReviewPage reviewHistory(TrustedRequestContext a,ProjectRef p,UUID artifact,UUID after,int limit){return service(a,p).reviewHistory(a,p,artifact,after,limit);}
 public DesignReview myReview(TrustedRequestContext a,ProjectRef p,UUID id){return service(a,p).myReview(a,p,id);}
 public List<DesignReviewAction> reviewActions(TrustedRequestContext a,ProjectRef p,UUID id){return service(a,p).reviewActions(a,p,id);}
 public DesignReview transferReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,SubjectRef r,String reason){return service(a,p).transferReview(a,p,id,request,r,reason);}
 public DesignReview cancelReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,String reason){return service(a,p).cancelReview(a,p,id,request,reason);}
 public DesignReview submitReview(TrustedRequestContext a,ProjectRef p,UUID id,UUID request,String decision,String notes){return service(a,p).submitReview(a,p,id,request,decision,notes);}
}
