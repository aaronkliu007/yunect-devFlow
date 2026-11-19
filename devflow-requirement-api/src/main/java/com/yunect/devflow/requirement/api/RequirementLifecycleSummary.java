package com.yunect.devflow.requirement.api;
public record RequirementLifecycleSummary(long requirementVersion,RequirementLifecycle lifecycle,String ownerIssuer,String ownerSubject) {}
