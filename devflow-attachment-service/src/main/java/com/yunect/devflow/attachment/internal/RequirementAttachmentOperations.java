package com.yunect.devflow.attachment.internal;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import org.yunect.foundation.file.FileUpload;

public interface RequirementAttachmentOperations {
 UUID upload(TrustedRequestContext actor,ProjectRef project,UUID id,UUID requirement,long version,FileUpload upload);
 RequirementAttachmentService.Download open(TrustedRequestContext actor,ProjectRef project,UUID id);
 RequirementAttachmentService.AttachmentPage list(TrustedRequestContext actor,ProjectRef project,UUID requirement,long version,UUID after,int limit);
 RequirementAttachmentService.PendingPage pending(TrustedRequestContext actor,ProjectRef project,UUID requirement,long version);
 void delete(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request);
 void cancelPending(TrustedRequestContext actor,ProjectRef project,UUID id);
}
