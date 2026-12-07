package com.yunect.devflow.attachment.internal;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import org.yunect.foundation.file.FileUpload;
public interface WorkItemAttachmentOperations {
 UUID upload(TrustedRequestContext a,ProjectRef p,UUID id,UUID item,FileUpload upload);
 WorkItemAttachmentService.Download open(TrustedRequestContext a,ProjectRef p,UUID id);
 WorkItemAttachmentService.Page list(TrustedRequestContext a,ProjectRef p,UUID item,UUID after,int limit);
 WorkItemAttachmentService.PendingPage pending(TrustedRequestContext a,ProjectRef p,UUID item);
 void delete(TrustedRequestContext a,ProjectRef p,UUID id,UUID request);
 void cancelPending(TrustedRequestContext a,ProjectRef p,UUID id);
}
