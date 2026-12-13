package com.yunect.devflow.tenant.api;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
/** Tenant-owned directory; caller must supply an already verified subject. */
public interface TenantMembershipDirectoryPort {
    TenantChoices choices(SubjectRef subject);
    default TenantChoicePage choicesPage(SubjectRef subject,String after,int limit){
        if(limit<1||limit>100||after!=null&&(after.isBlank()||after.length()>128))throw new IllegalArgumentException("invalid tenant page");var all=choices(subject);var rows=all.items().stream().sorted(java.util.Comparator.comparing(x->x.id().value())).filter(x->after==null||x.id().value().compareTo(after)>0).toList();var visible=rows.subList(0,Math.min(limit,rows.size()));return new TenantChoicePage(visible,rows.size()>limit?visible.getLast().id().value():null,all.incomplete());
    }
    /** The caller must authorize directory search for the specific project before and after this call. */
    TenantMemberCandidates searchMembers(TrustedRequestContext context, TenantId tenant, String query);
    /** Caller must authorize project directory access before and after this operation. */
    TenantMemberSubjectPage activeSubjects(TrustedRequestContext context,TenantId tenant,String issuer,String after,int limit);
}
