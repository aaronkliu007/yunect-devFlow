package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.api.*;
import java.io.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** Bounded cross-project traversal; results are independently authorized on every request. */
@RestController
@RequestMapping("/api/v1/my/test-assignments/batches")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class PersonalTestAssignmentBatchController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final TenantMembershipDirectoryPort memberships;private final ProjectDirectoryPort projects;private final ProjectInvitationPort invitations;private final ProjectAccessPort access;private final TestAssignmentQueryPort tests;private TestCaseSearchPort numbers;
 @org.springframework.beans.factory.annotation.Autowired(required=false) void setNumbers(TestCaseSearchPort numbers){this.numbers=numbers;}
 public PersonalTestAssignmentBatchController(OidcContextFactory identities,ProjectContextFactory contexts,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,ProjectAccessPort access,TestAssignmentQueryPort tests){this.identities=identities;this.contexts=contexts;this.memberships=memberships;this.projects=projects;this.invitations=invitations;this.access=access;this.tests=tests;}
 public record Batch(List<PersonalTestAssignmentsController.Entry> items,String nextCursor,boolean incomplete){public Batch{items=List.copyOf(items);}}
 static final class BatchUnavailable extends IllegalStateException {BatchUnavailable(Throwable cause){super("test assignment batch temporarily unavailable",cause);}}
 private record Cursor(String projects,int offset,UUID after,String tenant,String project){}
 private static String encode(Cursor c){try{var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeByte(1);out.writeUTF(c.projects());out.writeInt(c.offset());out.writeUTF(c.after()==null?"":c.after().toString());out.writeUTF(c.tenant());out.writeUTF(c.project());return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());}catch(IOException impossible){throw new IllegalStateException(impossible);}}
 private static Cursor decode(String value){try{if(value==null||value.length()>4096)throw new IllegalArgumentException();var in=new DataInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(value)));if(in.readByte()!=1)throw new IllegalArgumentException();var projects=in.readUTF();int offset=in.readInt();var after=in.readUTF();var tenant=in.readUTF();var project=in.readUTF();if(in.available()!=0||projects.length()>2048||offset<0||offset>30||tenant.length()>64||project.length()>128||tenant.isEmpty()!=project.isEmpty()||!after.isEmpty()&&tenant.isEmpty())throw new IllegalArgumentException();return new Cursor(projects,offset,after.isEmpty()?null:UUID.fromString(after),tenant,project);}catch(IOException|RuntimeException invalid){throw new IllegalArgumentException("invalid test assignment cursor");}}
 @GetMapping public ApiResponse<Batch> list(JwtAuthenticationToken auth,@RequestParam(required=false) String cursor){return ApiResponse.success(collect(auth,cursor));}
 Batch collect(JwtAuthenticationToken auth,String encoded){
  var state=encoded==null?new Cursor("",0,null,"",""):decode(encoded);String projectCursor=state.projects().isEmpty()?null:state.projects();int offset=state.offset();UUID after=state.after();
  var page=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,projectCursor);int anchor=offset==page.projects().size()&&after==null?offset-1:offset;
  if(offset>page.projects().size()||!state.tenant().isEmpty()&&(anchor<0||anchor>=page.projects().size()||!state.tenant().equals(page.projects().get(anchor).tenantId().value())||!state.project().equals(page.projects().get(anchor).localId())))throw new IllegalArgumentException("project list changed; restart test assignments");
  boolean incomplete=page.incomplete();int requests=0,projectPages=1;var rows=new ArrayList<PersonalTestAssignmentsController.Entry>();var visited=new HashSet<String>();if(projectCursor!=null)visited.add(projectCursor);
  while(requests<30){
   if(offset>=page.projects().size()){
    if(page.nextCursor()==null){projectCursor=null;break;}if(!visited.add(page.nextCursor()))throw new IllegalStateException("repeated project cursor");projectCursor=page.nextCursor();offset=0;after=null;
    if(projectPages>=5){page=null;break;}page=PersonalProjectPages.page(auth,identities,memberships,projects,invitations,projectCursor);projectPages++;incomplete|=page.incomplete();continue;
   }
   var ref=page.projects().get(offset);requests++;
   try{var context=contexts.forProject(auth,ref);var summary=projects.get(context,ref);try{access.requireAccess(context,ref,ProjectAction.EXECUTE_TESTS);}catch(ProjectAccessDeniedException denied){offset++;after=null;continue;}
    var items=tests.myAssignmentsPage(context,ref,after,100);if(items.items().size()>100 || items.nextCursor()!=null&&(items.items().isEmpty()||items.nextCursor().equals(after)))throw new IllegalStateException("invalid assignment page");
    var ids=items.items().stream().map(TestAssignment::caseId).distinct().toList();Map<UUID,Long> resolved=Map.of();if(!ids.isEmpty())try{if(numbers==null)throw new IllegalStateException("numbers unavailable");resolved=numbers.publicNumbers(context,ref,ids);if(resolved==null)throw new IllegalStateException("numbers unavailable");if(!resolved.keySet().containsAll(ids))incomplete=true;}catch(ProjectAccessDeniedException|com.yunect.devflow.security.api.TenantAccessDeniedException|SecurityException denied){throw denied;}catch(RuntimeException unavailable){resolved=Map.of();incomplete=true;}
    projects.get(contexts.forProject(auth,ref),ref);access.requireAccess(contexts.forProject(auth,ref),ref,ProjectAction.EXECUTE_TESTS);
    for(var item:items.items())rows.add(new PersonalTestAssignmentsController.Entry(summary,item,resolved.get(item.caseId())));
    if(items.nextCursor()!=null){after=items.nextCursor();continue;}
   }catch(ProjectAccessDeniedException|com.yunect.devflow.security.api.TenantAccessDeniedException|SecurityException denied){incomplete=true;}
   catch(RuntimeException unavailable){throw new BatchUnavailable(unavailable);}
   offset++;after=null;
  }
  var denied=new HashSet<ProjectRef>();for(var ref:rows.stream().map(row->row.project().project()).distinct().toList())try{projects.get(contexts.forProject(auth,ref),ref);access.requireAccess(contexts.forProject(auth,ref),ref,ProjectAction.EXECUTE_TESTS);}catch(RuntimeException failure){denied.add(ref);}if(!denied.isEmpty()){rows.removeIf(row->denied.contains(row.project().project()));incomplete=true;}
  String next=null;if(page==null)next=encode(new Cursor(projectCursor,0,null,"",""));else if(offset<page.projects().size()||page.nextCursor()!=null){var ref=offset<page.projects().size()?page.projects().get(offset):offset>0?page.projects().get(offset-1):null;next=encode(new Cursor(projectCursor==null?"":projectCursor,offset,after,ref==null?"":ref.tenantId().value(),ref==null?"":ref.localId()));}
  return new Batch(rows,next,incomplete);
 }
 public record ProjectKey(String tenant,String project){}
 public record ValidateRequest(List<ProjectKey> projects){}
 public record Validation(List<ProjectKey> denied){public Validation{denied=List.copyOf(denied);}}
 @PostMapping("/validate") public ApiResponse<Validation> validate(JwtAuthenticationToken auth,@RequestBody ValidateRequest request){
  identities.authenticatedSubject(auth);if(request==null||request.projects()==null||request.projects().size()>100)throw new IllegalArgumentException("invalid project validation");var denied=new ArrayList<ProjectKey>();var seen=new HashSet<ProjectKey>();
  for(var key:request.projects()){if(key==null||key.tenant()==null||key.project()==null||key.tenant().isBlank()||key.project().isBlank()||key.tenant().length()>64||key.project().length()>128||!key.tenant().equals(key.tenant().strip())||!key.project().equals(key.project().strip())||!seen.add(key))throw new IllegalArgumentException("invalid project validation");var ref=new ProjectRef(new TenantId(key.tenant()),key.project());try{projects.get(contexts.forProject(auth,ref),ref);access.requireAccess(contexts.forProject(auth,ref),ref,ProjectAction.EXECUTE_TESTS);}catch(ProjectAccessDeniedException|com.yunect.devflow.security.api.TenantAccessDeniedException|SecurityException failure){denied.add(key);}}
  return ApiResponse.success(new Validation(denied));
 }
 @ExceptionHandler({ProjectAccessDeniedException.class,com.yunect.devflow.security.api.TenantAccessDeniedException.class,SecurityException.class}) public org.springframework.http.ResponseEntity<Void> denied(){return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(BatchUnavailable.class) public org.springframework.http.ResponseEntity<Void> unavailable(){return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE).build();}
 @ExceptionHandler(IllegalArgumentException.class) public org.springframework.http.ResponseEntity<Void> invalid(){return org.springframework.http.ResponseEntity.badRequest().build();}
}
