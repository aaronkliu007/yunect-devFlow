package com.yunect.devflow.workitem.api;
import java.util.UUID;
public record WorkItemParent(long revision,UUID parentId) {}
