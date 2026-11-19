package com.yunect.devflow.requirement.api;
public record RequirementAcceptanceOwner(long revision,String issuer,String subject,boolean eligible) {
 public RequirementAcceptanceOwner(long revision,String issuer,String subject){this(revision,issuer,subject,issuer!=null && subject!=null);}
}
