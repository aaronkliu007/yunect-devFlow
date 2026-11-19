package com.yunect.devflow.requirement.api;
public record RequirementLifecycle(long revision,String status,Long acceptedRequirementVersion,boolean acceptanceOutdated) {}
