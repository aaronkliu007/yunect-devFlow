package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemCustomFields;
import java.util.*;

final class TenantScopedWorkItemCustomFields implements WorkItemCustomFieldsPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;
 TenantScopedWorkItemCustomFields(TenantModuleDataSources sources,ProjectAccessPort access){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);}
 private WorkItemCustomFields delegate(TrustedRequestContext actor,ProjectRef project){return new WorkItemCustomFields(sources.require(actor,project.tenantId(),"work-item"),access);}
 public List<Field> fields(TrustedRequestContext a,ProjectRef p){return delegate(a,p).fields(a,p);}
 public Field create(TrustedRequestContext a,ProjectRef p,UUID id,String name,Kind type,List<String> options){return delegate(a,p).create(a,p,id,name,type,options);}
 public Field configure(TrustedRequestContext a,ProjectRef p,UUID id,long revision,String name,boolean enabled,List<String> options){return delegate(a,p).configure(a,p,id,revision,name,enabled,options);}
 public FieldHistoryPage fieldHistory(TrustedRequestContext a,ProjectRef p,UUID id,Long before,int limit){return delegate(a,p).fieldHistory(a,p,id,before,limit);}
 public List<Value> values(TrustedRequestContext a,ProjectRef p,WorkItemId item){return delegate(a,p).values(a,p,item);}
 public Map<UUID,Map<UUID,String>> valuesForItems(TrustedRequestContext a,ProjectRef p,List<UUID> items,List<UUID> fields){return delegate(a,p).valuesForItems(a,p,items,fields);}
 public HistoryPage history(TrustedRequestContext a,ProjectRef p,WorkItemId item,UUID id,Long before,int limit){return delegate(a,p).history(a,p,item,id,before,limit);}
 public Value setValue(TrustedRequestContext a,ProjectRef p,WorkItemId item,UUID id,long expected,long fieldRevision,UUID request,String value){return delegate(a,p).setValue(a,p,item,id,expected,fieldRevision,request,value);}
}
