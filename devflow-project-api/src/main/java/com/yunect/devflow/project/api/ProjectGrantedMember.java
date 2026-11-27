package com.yunect.devflow.project.api;

import java.util.Set;

public record ProjectGrantedMember(String issuer,String subject,Set<ProjectAction> permissions,long revision,boolean active) {
    public ProjectGrantedMember { permissions=Set.copyOf(permissions); }
}
