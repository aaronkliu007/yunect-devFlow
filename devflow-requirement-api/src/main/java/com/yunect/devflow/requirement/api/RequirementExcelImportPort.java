package com.yunect.devflow.requirement.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

/** Project-scoped import operations; batch cleanup is an independent maintenance concern. */
public interface RequirementExcelImportPort {
 record Preview(UUID id,String state,List<RequirementVersion> items) { public Preview { items=List.copyOf(items); } }
 record UpdateRow(UUID requirementId,long number,long expectedVersion,String oldTitle,String oldDescription,String newTitle,String newDescription,boolean changed) {}
 record UpdatePreview(UUID id,String state,List<UpdateRow> items) { public UpdatePreview { items=List.copyOf(items); } }
 record UpdateExport(byte[] content,Long nextAfter) {}
 byte[] template(TrustedRequestContext actor,ProjectRef project);
 UUID createPreview(TrustedRequestContext actor,ProjectRef project,String filename,InputStream content);
 Preview getPreview(TrustedRequestContext actor,ProjectRef project,UUID id);
 void cancelPreview(TrustedRequestContext actor,ProjectRef project,UUID id);
 Preview confirm(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request);
 UpdateExport updateTemplate(TrustedRequestContext actor,ProjectRef project,long after);
 UUID createUpdatePreview(TrustedRequestContext actor,ProjectRef project,String filename,InputStream content);
 UpdatePreview getUpdatePreview(TrustedRequestContext actor,ProjectRef project,UUID id);
 void cancelUpdatePreview(TrustedRequestContext actor,ProjectRef project,UUID id);
 UpdatePreview confirmUpdate(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request);
}
