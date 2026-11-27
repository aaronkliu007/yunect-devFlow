package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.io.*;
import java.util.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Stateless, bounded project discovery; every returned project still requires its own authorization. */
final class PersonalProjectPages {
 private static final int PAGE_SIZE=30;
 record Page(List<ProjectRef> projects,String nextCursor,boolean incomplete){Page{projects=List.copyOf(projects);}}
 private record Cursor(String tenant,boolean invitations,String after,String owner,String inviteProject,String inviteId){}
 private static String encode(Cursor c){try{var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeUTF(c.tenant());out.writeBoolean(c.invitations());for(var value:List.of(c.after(),c.owner(),c.inviteProject(),c.inviteId()))out.writeUTF(value);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());}catch(IOException e){throw new IllegalStateException(e);}}
 private static Cursor decode(String value){try{if(value==null||value.length()>2048)throw new IllegalArgumentException();var in=new DataInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(value)));var c=new Cursor(in.readUTF(),in.readBoolean(),in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF());if(in.available()!=0||c.tenant().isBlank()||c.tenant().length()>128||c.after().length()>128||c.owner().length()>64||c.inviteProject().length()>128||c.inviteId().length()>36)throw new IllegalArgumentException();return c;}catch(IOException|RuntimeException invalid){throw new IllegalArgumentException("invalid project cursor");}}
 static Page page(JwtAuthenticationToken auth,OidcContextFactory identities,TenantMembershipDirectoryPort memberships,ProjectDirectoryPort projects,ProjectInvitationPort invitations,String cursor){
  var subject=identities.authenticatedSubject(auth);var first=memberships.choicesPage(subject,null,1);if(first.items().size()>1)throw new IllegalStateException("invalid tenant page");if(first.items().isEmpty()){if(cursor!=null)throw new IllegalArgumentException("invalid project cursor");return new Page(List.of(),null,first.incomplete());}boolean incomplete=first.incomplete();
  var c=cursor==null?new Cursor(first.items().getFirst().id().value(),false,"","","",""):decode(cursor);var tenant=new TenantId(c.tenant());var context=identities.create(auth,tenant,UUID.randomUUID().toString());var found=new LinkedHashSet<ProjectRef>();String next;
  if(!c.invitations()){
   if(!c.owner().isEmpty()||!c.inviteProject().isEmpty()||!c.inviteId().isEmpty())throw new IllegalArgumentException("invalid project cursor");var after=c.after().isEmpty()?null:c.after();var source=projects.listPage(context,tenant,after,PAGE_SIZE);if(source.items().size()>PAGE_SIZE||source.nextCursor()!=null&&(source.nextCursor().isBlank()||source.nextCursor().length()>128||Objects.equals(after,source.nextCursor())))throw new IllegalStateException("invalid project page");for(var item:source.items()){if(!item.project().tenantId().equals(tenant))throw new IllegalStateException("invalid project scope");found.add(item.project());}next=source.nextCursor()==null?encode(new Cursor(c.tenant(),true,"","","","")):encode(new Cursor(c.tenant(),false,source.nextCursor(),"","",""));
  }else{
   if(!c.after().isEmpty())throw new IllegalArgumentException("invalid project cursor");boolean has=!c.owner().isEmpty()||!c.inviteProject().isEmpty()||!c.inviteId().isEmpty();var after=has?new ProjectInvitationCursor(c.owner(),c.inviteProject(),UUID.fromString(c.inviteId())):null;var source=invitations.incomingPage(context,tenant,after,PAGE_SIZE);if(source.items().size()>PAGE_SIZE||after!=null&&after.equals(source.nextCursor()))throw new IllegalStateException("invalid invitation page");for(var item:source.items())if(item.status()==InvitationStatus.ACCEPTED&&item.homeTenant().equals(tenant)&&item.targetIssuer().equals(subject.issuer())&&item.targetSubject().equals(subject.subject()))found.add(item.project());var n=source.nextCursor();if(n!=null)next=encode(new Cursor(c.tenant(),true,"",n.ownerTenant(),n.projectId(),n.id().toString()));else{var following=memberships.choicesPage(subject,c.tenant(),1);if(following.items().size()>1)throw new IllegalStateException("invalid tenant page");incomplete|=following.incomplete();if(following.items().isEmpty())next=null;else{var nextTenant=following.items().getFirst().id().value();if(nextTenant.equals(c.tenant()))throw new IllegalStateException("invalid tenant cursor");next=encode(new Cursor(nextTenant,false,"","","",""));}}
  }
  return new Page(List.copyOf(found),next,incomplete);
 }
}
