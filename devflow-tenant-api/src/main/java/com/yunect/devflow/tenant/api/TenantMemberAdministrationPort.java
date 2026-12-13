package com.yunect.devflow.tenant.api;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;

/** Tenant-owned membership mutation; caller must supply a verified subject. */
public interface TenantMemberAdministrationPort {
    record Member(String subject,String status,boolean administrator) { }
    record Page(List<Member> items,String nextCursor) { public Page {items=List.copyOf(items);} }
    void addMember(TrustedRequestContext actor,TenantId tenant,SubjectRef member);
    Page list(TrustedRequestContext actor,TenantId tenant,String issuer,String after,int limit);
    java.util.Optional<Member> find(TrustedRequestContext actor,TenantId tenant,SubjectRef member);
    java.util.Map<String,Member> findMany(TrustedRequestContext actor,TenantId tenant,String issuer,List<String> subjects);
    void suspend(TrustedRequestContext actor,TenantId tenant,SubjectRef member);
    void restore(TrustedRequestContext actor,TenantId tenant,SubjectRef member);
}
