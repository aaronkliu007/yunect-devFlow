package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementExcelImportPort;
import com.yunect.devflow.requirement.internal.RequirementExcelImportService;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.io.InputStream;
import java.util.Objects;
import java.util.UUID;

/** Routes each import operation to the current tenant's requirement store. */
final class TenantScopedRequirementExcelImport implements RequirementExcelImportPort {
 private final TenantModuleDataSources sources; private final ProjectAccessPort access;
 TenantScopedRequirementExcelImport(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 private RequirementExcelImportPort delegate(TrustedRequestContext actor,ProjectRef project){Objects.requireNonNull(project);return new RequirementExcelImportService(sources.require(actor,project.tenantId(),"requirement"),access);}
 public byte[] template(TrustedRequestContext actor,ProjectRef project){return delegate(actor,project).template(actor,project);}
 public UUID createPreview(TrustedRequestContext actor,ProjectRef project,String filename,InputStream input){return delegate(actor,project).createPreview(actor,project,filename,input);}
 public Preview getPreview(TrustedRequestContext actor,ProjectRef project,UUID id){return delegate(actor,project).getPreview(actor,project,id);}
 public void cancelPreview(TrustedRequestContext actor,ProjectRef project,UUID id){delegate(actor,project).cancelPreview(actor,project,id);}
 public Preview confirm(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request){return delegate(actor,project).confirm(actor,project,id,request);}
 public UpdateExport updateTemplate(TrustedRequestContext actor,ProjectRef project,long after){return delegate(actor,project).updateTemplate(actor,project,after);}
 public UUID createUpdatePreview(TrustedRequestContext actor,ProjectRef project,String filename,InputStream input){return delegate(actor,project).createUpdatePreview(actor,project,filename,input);}
 public UpdatePreview getUpdatePreview(TrustedRequestContext actor,ProjectRef project,UUID id){return delegate(actor,project).getUpdatePreview(actor,project,id);}
 public void cancelUpdatePreview(TrustedRequestContext actor,ProjectRef project,UUID id){delegate(actor,project).cancelUpdatePreview(actor,project,id);}
 public UpdatePreview confirmUpdate(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request){return delegate(actor,project).confirmUpdate(actor,project,id,request);}
}
