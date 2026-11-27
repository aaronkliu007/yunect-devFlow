package com.yunect.devflow.workitem.api;
import java.util.UUID;
public record WorkItemMilestone(long revision,UUID targetId,Long targetRevision,String targetName) {}
