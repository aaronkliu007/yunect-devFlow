package com.yunect.devflow.attachment.internal;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import org.yunect.foundation.file.FileUpload;
public interface TestExecutionEvidenceOperations {
 UUID upload(TrustedRequestContext a,ProjectRef p,UUID id,UUID caseId,UUID execution,FileUpload upload);
 TestExecutionEvidenceService.Download open(TrustedRequestContext a,ProjectRef p,UUID id);
 TestExecutionEvidenceService.Page list(TrustedRequestContext a,ProjectRef p,UUID caseId,UUID execution,UUID after,int limit);
 TestExecutionEvidenceService.PendingPage pending(TrustedRequestContext a,ProjectRef p,UUID caseId,UUID execution);
 void delete(TrustedRequestContext a,ProjectRef p,UUID id,UUID request);
 void cancelPending(TrustedRequestContext a,ProjectRef p,UUID id);
}
