package com.yunect.devflow.tenant.api;

public record TenantMemberCandidate(String issuer, String subject, String displayName) {
    public TenantMemberCandidate(String issuer,String subject){this(issuer,subject,null);}
}
