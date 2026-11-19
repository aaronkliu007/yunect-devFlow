package com.yunect.devflow.workitem.api;
import java.util.UUID;
public record WorkItemTargetVersion(long revision,UUID targetId,Long targetRevision,String targetName) {}
