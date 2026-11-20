package com.yunect.devflow.workitem.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
public interface WorkItemAcknowledgementPort {
 WorkItemAcknowledgement current(TrustedRequestContext actor,ProjectRef project,WorkItemId item);
 WorkItemAcknowledgement acknowledge(TrustedRequestContext actor,ProjectRef project,WorkItemId item,long assignmentVersion,UUID requestId);
}
