package com.yunect.devflow.requirement.api;
import java.util.UUID;
public record RequirementTargetVersion(long revision,UUID targetId,Long targetRevision,String targetName) {}
