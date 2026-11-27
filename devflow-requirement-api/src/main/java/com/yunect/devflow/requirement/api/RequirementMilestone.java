package com.yunect.devflow.requirement.api;
import java.util.UUID;
public record RequirementMilestone(long revision,UUID targetId,Long targetRevision,String targetName) {}
