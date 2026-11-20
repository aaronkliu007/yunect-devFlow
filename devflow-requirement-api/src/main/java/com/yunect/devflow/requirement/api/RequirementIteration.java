package com.yunect.devflow.requirement.api;
import java.util.UUID;
public record RequirementIteration(long revision,UUID targetId,Long targetRevision,String targetName) {}
