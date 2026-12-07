package com.yunect.devflow.project.api;

public record ProjectMemberChoice(String issuer, String subject, String displayName) {
    public ProjectMemberChoice(String issuer,String subject){this(issuer,subject,null);}
}
