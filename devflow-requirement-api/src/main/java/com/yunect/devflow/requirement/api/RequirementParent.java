package com.yunect.devflow.requirement.api;
import java.util.UUID;
public record RequirementParent(long revision, UUID parentId) {}
