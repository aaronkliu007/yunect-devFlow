package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.util.UUID;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers class LocalCoreWorkflowTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("local_core").withUsername("local_core").withPassword("test_password");
 @Test void localLoginSupportsProjectWorkAndLogoutWithoutIdentity() {
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
     "devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.identity.live-check.enabled=true","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true","devflow.requirement.api.enabled=true","devflow.modules.requirement.enabled=true","devflow.modules.test-management.enabled=true","devflow.modules.time.enabled=true","devflow.modules.release.enabled=true","devflow.modules.baseline.enabled=true","devflow.modules.personal-workbench.enabled=true")
   .run(context->{
    assertThat(context).hasNotFailed();assertThat(context).doesNotHaveBean(IdentityAvailabilityFilter.class);var source=context.getBean(DataSource.class);var id=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"local-user","DevFlow-test-2026".toCharArray());
    var tenant=new TenantId("local-team");new JdbcTenantBootstrap(source).createFirst(tenant,"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
    var jdbc=new JdbcTemplate(source);
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var result=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"local-user\",\"password\":\"DevFlow-test-2026\"}"))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(result,"$.token");
    mvc.perform(get("/api/local-auth/me").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.issuer").value(LocalSecurityConfiguration.LOCAL_ISSUER)).andExpect(jsonPath("$.subject").value(id.toString()));
    mvc.perform(get("/api/local-auth/me")).andExpect(status().isUnauthorized());
    var memberResult=mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"developer\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String memberId=com.jayway.jsonpath.JsonPath.read(memberResult,"$.id");
    var memberLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"developer\",\"password\":\"DevFlow-test-2026\"}"))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String memberToken=com.jayway.jsonpath.JsonPath.read(memberLogin,"$.token");
    mvc.perform(get("/api/v1/tenants/local-team/local-members/lookup").param("username","developer").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].username").value("developer")).andExpect(jsonPath("$.items[0].status").value("ACTIVE"));
    mvc.perform(get("/api/v1/tenants/local-team/local-members/lookup").param("username","developer").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/tenants/local-team/local-members/lookup").param("username","missing").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"intruder\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/tenants/local-team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"projectId\":\"project\",\"name\":\"First project\"}")).andExpect(status().isOk());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates").param("query","devel").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value(memberId)).andExpect(jsonPath("$.result.items[0].displayName").value("developer"));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates/local").param("query","devel").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value(memberId));
    var outsider=UUID.randomUUID();new LocalAccountStore(source,new Pbkdf2PasswordHasher()).create(outsider,"outsider","DevFlow-test-2026".toCharArray());
    new LocalAccountStore(source,new Pbkdf2PasswordHasher()).setDisplayName(outsider,"张三");
    mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"newhire\",\"password\":\"DevFlow-test-2026\",\"displayName\":\"张三\"}")).andExpect(status().isCreated());
    mvc.perform(get("/api/v1/tenants/local-team/local-members/search").param("query","张三").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].username").value("newhire")).andExpect(jsonPath("$.items[0].displayName").value("张三"));
    mvc.perform(get("/api/v1/tenants/local-team/local-members/search").param("query","张三").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"x-target\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isCreated());
    for(int n=0;n<101;n++)jdbc.update("INSERT INTO local_accounts(id,username,password_hash,status,created_at) SELECT ?,?,password_hash,'ACTIVE',UTC_TIMESTAMP(6) FROM local_accounts WHERE id=?",UUID.randomUUID().toString(),"a"+String.format(java.util.Locale.ROOT,"%03d",n)+"x-target",id.toString());
    mvc.perform(get("/api/v1/tenants/local-team/local-members/search").param("query","x-target").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].username").value("x-target")).andExpect(jsonPath("$.incomplete").value(false));
    var pagedIds=new java.util.ArrayList<String>();
    for(int n=0;n<120;n++){String uid=new UUID(0,n+1).toString();pagedIds.add(uid);jdbc.update("INSERT INTO local_accounts(id,username,password_hash,status,created_at) SELECT ?,?,password_hash,'ACTIVE',UTC_TIMESTAMP(6) FROM local_accounts WHERE id=?",uid,"paged-"+String.format(java.util.Locale.ROOT,"%03d",n),id.toString());jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,'ACTIVE')","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,uid);}
    var allPaged=new java.util.HashSet<String>();String after=null;
    for(int page=0;page<3;page++){
      var request=get("/api/v1/tenants/local-team/local-members/search").param("query","paged-").header("Authorization","Bearer "+token);if(after!=null)request.param("after",after);
      var body=mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      java.util.List<String> ids=com.jayway.jsonpath.JsonPath.read(body,"$.items[*].id");ids.forEach(uid->assertThat(allPaged.add(uid)).isTrue());after=com.jayway.jsonpath.JsonPath.read(body,"$.nextCursor");if(page<2)assertThat(after).isNotNull();else assertThat(after).isNull();
    }
    assertThat(allPaged).containsExactlyInAnyOrderElementsOf(pagedIds);
    for(String uid:pagedIds){jdbc.update("DELETE FROM tenant_memberships WHERE tenant_id=? AND issuer=? AND subject_id=?","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,uid);jdbc.update("DELETE FROM local_accounts WHERE id=?",uid);}
    var sparseIds=new java.util.ArrayList<String>();
    for(int n=0;n<501;n++){String uid=new UUID(0,n+1000).toString();sparseIds.add(uid);jdbc.update("INSERT INTO local_accounts(id,username,password_hash,status,created_at) SELECT ?,?,password_hash,'ACTIVE',UTC_TIMESTAMP(6) FROM local_accounts WHERE id=?",uid,n==500?"discover-target":"sparse-"+String.format(java.util.Locale.ROOT,"%03d",n),id.toString());jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,'ACTIVE')","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,uid);}
    var sparseFirst=mvc.perform(get("/api/v1/tenants/local-team/local-members/search").param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.incomplete").value(true)).andReturn().getResponse().getContentAsString();
    String sparseCursor=com.jayway.jsonpath.JsonPath.read(sparseFirst,"$.nextCursor");
    mvc.perform(get("/api/v1/tenants/local-team/local-members/search").param("query","discover").param("after",sparseCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].username").value("discover-target"));
    String localCandidates="/api/v1/tenants/local-team/projects/project/member-candidates/local";
    var firstCandidate=mvc.perform(get(localCandidates).param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0)).andReturn().getResponse().getContentAsString();
    String candidateCursor=com.jayway.jsonpath.JsonPath.read(firstCandidate,"$.result.nextCursor");assertThat(candidateCursor).isNotNull();
    mvc.perform(get(localCandidates).param("query","discover").param("after",candidateCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value(sparseIds.getLast()));
    var candidatePage=mvc.perform(get(localCandidates).param("query","sparse-").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(20)).andReturn().getResponse().getContentAsString();
    String candidateNext=com.jayway.jsonpath.JsonPath.read(candidatePage,"$.result.nextCursor");var candidatePage2=mvc.perform(get(localCandidates).param("query","sparse-").param("after",candidateNext).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(20)).andReturn().getResponse().getContentAsString();
    java.util.List<String> candidates1=com.jayway.jsonpath.JsonPath.read(candidatePage,"$.result.items[*].subject"),candidates2=com.jayway.jsonpath.JsonPath.read(candidatePage2,"$.result.items[*].subject");assertThat(candidates1).containsExactlyElementsOf(sparseIds.subList(0,20));assertThat(candidates2).containsExactlyElementsOf(sparseIds.subList(20,40));
    jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=? AND issuer=? AND subject_id=?","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast());
    mvc.perform(get(localCandidates).param("query","discover").param("after",candidateCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    jdbc.update("UPDATE tenant_memberships SET status='ACTIVE' WHERE tenant_id=? AND issuer=? AND subject_id=?","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast());
    for(String uid:sparseIds)jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,uid,"VIEW");
    String purposeChoices="/api/v1/tenants/local-team/projects/project/members/local-purpose-choices";
    for(String purpose:java.util.List.of("testing","requirement-acceptance")){
      String action=purpose.equals("testing")?"EXECUTE_TESTS":"EDIT_REQUIREMENT";
      var initial=mvc.perform(get(purposeChoices).param("purpose",purpose).param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      String next=com.jayway.jsonpath.JsonPath.read(initial,"$.result.nextCursor");assertThat(next).isNotNull();
      mvc.perform(get(purposeChoices).param("purpose",purpose).param("query","discover").param("after",next).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
      jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),action);
      mvc.perform(get(purposeChoices).param("purpose",purpose).param("query","discover").param("after",next).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(sparseIds.getLast()));
      jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),action);
    }
    mvc.perform(get(purposeChoices).param("purpose","testing").param("query","discover").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(get(purposeChoices).param("purpose","invalid").param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    String verificationChoices="/api/v1/tenants/local-team/projects/project/members/local-verification-choices";
    var verificationFirst=mvc.perform(get(verificationChoices).param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0)).andReturn().getResponse().getContentAsString();
    String verificationCursor=com.jayway.jsonpath.JsonPath.read(verificationFirst,"$.result.nextCursor");assertThat(verificationCursor).isNotNull();
    mvc.perform(get(verificationChoices).param("query","discover").param("after",verificationCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"VERIFY_DEFECT");
    mvc.perform(get(verificationChoices).param("query","discover").param("after",verificationCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(sparseIds.getLast()));
    mvc.perform(get(verificationChoices).param("query","discover").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"VERIFY_DEFECT");
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"UPDATE_WORK_ITEM");
    String localChoices="/api/v1/tenants/local-team/projects/project/members/local-return-choices";
    var firstChoices=mvc.perform(get(localChoices).param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0)).andReturn().getResponse().getContentAsString();
    String choicesCursor=com.jayway.jsonpath.JsonPath.read(firstChoices,"$.result.nextCursor");assertThat(choicesCursor).isNotNull();
    mvc.perform(get(localChoices).param("query","discover").param("after",choicesCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(sparseIds.getLast()));
    mvc.perform(get(localChoices).param("query","discover").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"UPDATE_WORK_ITEM");
    mvc.perform(get(localChoices).param("query","discover").param("after",choicesCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
    String localAssignment="/api/v1/tenants/local-team/projects/project/members/local-choices";
    var assignmentFirst=mvc.perform(get(localAssignment).param("query","discover").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0)).andReturn().getResponse().getContentAsString();
    String assignmentCursor=com.jayway.jsonpath.JsonPath.read(assignmentFirst,"$.result.nextCursor");assertThat(assignmentCursor).isNotNull();
    mvc.perform(get(localAssignment).param("query","discover").param("after",assignmentCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(sparseIds.getLast()));
    var batch=mvc.perform(get(localAssignment).param("query","sparse-").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(20)).andReturn().getResponse().getContentAsString();
    java.util.List<String> batchIds=com.jayway.jsonpath.JsonPath.read(batch,"$.result.members[*].subject");String batchCursor=com.jayway.jsonpath.JsonPath.read(batch,"$.result.nextCursor");
    var batch2=mvc.perform(get(localAssignment).param("query","sparse-").param("after",batchCursor).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(20)).andReturn().getResponse().getContentAsString();
    java.util.List<String> batch2Ids=com.jayway.jsonpath.JsonPath.read(batch2,"$.result.members[*].subject");assertThat(batchIds).containsExactlyElementsOf(sparseIds.subList(0,20));assertThat(batch2Ids).containsExactlyElementsOf(sparseIds.subList(20,40));
    mvc.perform(get(localAssignment).param("query","discover").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    for(String uid:sparseIds.subList(0,sparseIds.size()-1))jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,uid);
    for(String uid:sparseIds.subList(0,sparseIds.size()-1)){jdbc.update("DELETE FROM tenant_memberships WHERE tenant_id=? AND issuer=? AND subject_id=?","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,uid);jdbc.update("DELETE FROM local_accounts WHERE id=?",uid);}
    mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"badname\",\"password\":\"DevFlow-test-2026\",\"displayName\":\""+"长".repeat(81)+"\"}")).andExpect(status().isBadRequest());
    assertThat(new LocalAccountStore(source,new Pbkdf2PasswordHasher()).findByUsername("badname")).isEmpty();
    mvc.perform(get("/api/v1/tenants/local-team/local-members/lookup").param("username","outsider").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates").param("query","outsider").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates").param("query","devel").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates/local").param("query","devel").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+memberId+"\",\"permissions\":[\"VIEW\"],\"expectedRevision\":0}")).andExpect(status().isOk());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/my/search/projects/batches").param("purpose","work-item").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    mvc.perform(get("/api/v1/my/search/projects/batches").param("purpose","work-item").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].project.localId").value("project"));
    mvc.perform(get("/api/v1/my/search/projects/batches").param("purpose","bad").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(post("/api/v1/tenants/local-team/projects/project/members/local-names").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"ids\":[\""+memberId+"\",\""+outsider+"\"]}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+memberId+"']").value("developer"))
      .andExpect(jsonPath("$.result.['"+outsider+"']").doesNotExist());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","devel").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(memberId)).andExpect(jsonPath("$.result.members[0].displayName").value("developer"));
    mvc.perform(get("/api/local-auth/profile").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("developer"));
    mvc.perform(put("/api/local-auth/profile").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"林晓\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("林晓"));
    for(int n=0;n<101;n++)jdbc.update("INSERT INTO local_accounts(id,username,password_hash,status,created_at,display_name) SELECT ?,?,password_hash,'ACTIVE',UTC_TIMESTAMP(6),? FROM local_accounts WHERE id=?",UUID.randomUUID().toString(),"aa-name-"+String.format(java.util.Locale.ROOT,"%03d",n),"林晓",id.toString());
    var targetId=new LocalAccountStore(source,new Pbkdf2PasswordHasher()).findByUsername("x-target").orElseThrow();
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+targetId+"\",\"permissions\":[\"VIEW\"],\"expectedRevision\":0}")).andExpect(status().isOk());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","x-target").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(targetId.toString()));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","x-target").param("purpose","testing").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
    mvc.perform(post("/api/v1/tenants/local-team/projects/project/members/local-names").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[\""+memberId+"\"]}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+memberId+"']").value("林晓"));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","林晓").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(memberId)).andExpect(jsonPath("$.result.members[0].displayName").value("林晓"));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/member-candidates").param("query","林晓").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value(memberId)).andExpect(jsonPath("$.result.items[0].displayName").value("林晓"));
    mvc.perform(get("/api/local-auth/profile")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/local-auth/profile").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("local-user"));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","devel").param("purpose","testing").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("purpose","work-item-return").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(id.toString()))));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("purpose","work-item-return").param("query","local-user").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(id.toString()))));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","local-user").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.hasItem(id.toString())));
    var item=UUID.randomUUID();var url="/api/v1/tenants/local-team/projects/project/work-items";
    mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+item+"\",\"title\":\"local task\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(item.toString()));
    mvc.perform(get(url+"/"+item).header("Authorization","Bearer "+token)).andExpect(status().isOk());
    // Completed items remain accessible and the exact completion request is replayable.
    var recoveryTask=UUID.randomUUID();String recoveryPath=url+"/"+recoveryTask;
    mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+recoveryTask+"\",\"title\":\"recovery task\"}")).andExpect(status().isOk());
    mvc.perform(put(recoveryPath+"/assignee").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":1,\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+id+"\"}")).andExpect(status().isOk());
    var resumeDate=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(2);String deferPath="/api/v1/my/deferred-work-items/local-team/project/"+recoveryTask;String deferBody="{\"deferred\":true,\"requestId\":\""+UUID.randomUUID()+"\",\"resumeOn\":\""+resumeDate+"\"}";
    mvc.perform(put(deferPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(deferBody)).andExpect(status().isOk());
    mvc.perform(put(deferPath).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(deferBody)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+recoveryTask+"')].deferredResumeOn").value(org.hamcrest.Matchers.hasItem(resumeDate.toString())));
    jdbc.update("UPDATE personal_deferred_work SET resume_on=? WHERE item_id=?",java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")),recoveryTask.toString());
    mvc.perform(put(deferPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(deferBody)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+recoveryTask+"')].deferred").value(org.hamcrest.Matchers.hasItem(false)));
    mvc.perform(patch(recoveryPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
    String completion="{\"expectedVersion\":3,\"status\":\"DONE\",\"requestId\":\""+UUID.randomUUID()+"\"}";
    mvc.perform(patch(recoveryPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(completion)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+recoveryTask+"')].item.status").value(org.hamcrest.Matchers.hasItem("DONE")));
    mvc.perform(get(recoveryPath).header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.id.value").value(recoveryTask.toString())).andExpect(jsonPath("$.result.status").value("DONE"))
      .andExpect(jsonPath("$.result.assigneeIssuer").value(LocalSecurityConfiguration.LOCAL_ISSUER)).andExpect(jsonPath("$.result.assigneeSubject").value(id.toString()));
    mvc.perform(patch(recoveryPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(completion))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(4));
    var blockedTask=UUID.randomUUID();String blockedPath=url+"/"+blockedTask;
    mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+blockedTask+"\",\"title\":\"blocked local task\"}")).andExpect(status().isOk());
    mvc.perform(patch(blockedPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":1,\"status\":\"BLOCKED\",\"reason\":\"waiting for dependency\",\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isOk());
    String resumeBody="{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\",\"reason\":\"dependency resolved\",\"requestId\":\""+UUID.randomUUID()+"\"}";
    mvc.perform(patch(blockedPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(resumeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
    mvc.perform(patch(blockedPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(resumeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
    mvc.perform(get(blockedPath+"/history").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[1].reason").value("dependency resolved"));
    var createdKey=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"msgFlow\",\"scopes\":[\"work-items:read\"],\"validDays\":7}"))
      .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String apiKey=com.jayway.jsonpath.JsonPath.read(createdKey,"$.secret");String keyId=com.jayway.jsonpath.JsonPath.read(createdKey,"$.id");
    mvc.perform(get("/api/open/v1/me").header("X-API-Key",apiKey)).andExpect(status().isOk())
      .andExpect(jsonPath("$.accountId").value(id.toString())).andExpect(jsonPath("$.username").value("local-user"))
      .andExpect(jsonPath("$.scopes[0]").value("work-items:read"));
    mvc.perform(get("/api/open/v1/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    var caseId=UUID.randomUUID();var casePath="/api/v1/tenants/local-team/projects/project/test-cases";
    mvc.perform(post(casePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+caseId+"\",\"title\":\"Login case\",\"steps\":\"Log in\",\"expected\":\"Success\"}")).andExpect(status().isOk());
    var caseKeyResponse=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"case reader\",\"scopes\":[\"test-cases:read\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String caseKey=com.jayway.jsonpath.JsonPath.read(caseKeyResponse,"$.secret"),openCases="/api/open/v1/tenants/local-team/projects/project/test-cases";
    mvc.perform(get(openCases+"/search").param("q","CASE-1").header("X-API-Key",caseKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(caseId.toString())).andExpect(jsonPath("$.result.items[0].code").value("CASE-00001"));
    mvc.perform(get(openCases+"/"+caseId).header("X-API-Key",caseKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("Login case"));
    mvc.perform(get(openCases+"/search").param("q","1").header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get("/api/open/v1/tenants").header("X-API-Key",caseKey)).andExpect(status().isOk());
    var guestHome=new TenantId("guest-home");context.getBean(com.yunect.devflow.tenant.api.TenantRegistryAdminPort.class).register(new com.yunect.devflow.tenant.api.RegisterTenantCommand(guestHome,"协作中心"));
    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",guestHome.value(),LocalSecurityConfiguration.LOCAL_ISSUER,outsider.toString(),"ACTIVE");
    var guestLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"outsider\",\"password\":\"DevFlow-test-2026\"}"))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String guestToken=com.jayway.jsonpath.JsonPath.read(guestLogin,"$.token");
    var guestKeyResponse=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+guestToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"guest\",\"scopes\":[\"work-items:read\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String guestKey=com.jayway.jsonpath.JsonPath.read(guestKeyResponse,"$.secret"),invitationId=UUID.randomUUID().toString();
    String invitationPath="/api/v1/tenants/local-team/projects/project/invitations";
    mvc.perform(post(invitationPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+invitationId+"\",\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+outsider+"\",\"homeTenant\":\"guest-home\",\"permissions\":[\"VIEW\"],\"expiresAt\":\""+java.time.Instant.now().plusSeconds(3600)+"\"}"))
      .andExpect(status().isOk());
    String invitedUrl="/api/open/v1/tenants/guest-home/invited-projects";
    mvc.perform(get(invitedUrl).header("X-API-Key",guestKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    mvc.perform(post("/api/v1/tenants/guest-home/invitations/local-team/project/"+invitationId+"/accept").header("Authorization","Bearer "+guestToken)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","张三").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value(outsider.toString()));
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/members/choices").param("query","张三").param("purpose","work-item-return").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.members.length()").value(0));
    mvc.perform(get(invitedUrl).header("X-API-Key",guestKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].project.tenantId.value").value("local-team"))
      .andExpect(jsonPath("$.result.items[0].project.localId").value("project"));
    mvc.perform(get("/api/open/v1/tenants/local-team/invited-projects").header("X-API-Key",guestKey)).andExpect(status().isForbidden());
    mvc.perform(get(invitedUrl).param("afterTenant","local-team").header("X-API-Key",guestKey)).andExpect(status().isBadRequest());
    mvc.perform(post(invitationPath+"/"+invitationId+"/revoke").header("Authorization","Bearer "+token)).andExpect(status().isOk());
    mvc.perform(get(invitedUrl).header("X-API-Key",guestKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    mvc.perform(get("/api/open/v1/tenants").header("X-API-Key",apiKey)).andExpect(status().isOk()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")))
      .andExpect(jsonPath("$.result.items[0].id.value").value("local-team"));
    mvc.perform(get("/api/open/v1/tenants/local-team/projects").header("X-API-Key",apiKey)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].project.localId").value("project"));
    mvc.perform(get("/api/open/v1/tenants/other/projects").header("X-API-Key",apiKey)).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
    mvc.perform(get("/api/open/v1/tenants").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
    var openSearch="/api/open/v1/tenants/local-team/projects/project/work-items/search";
    mvc.perform(get(openSearch).param("q","TASK-1").header("X-API-Key",apiKey)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].id").value(item.toString())).andExpect(jsonPath("$.result.items[0].code").value("TASK-00001"));
    var openCreate="/api/open/v1/tenants/local-team/projects/project/work-items";
    var createdViaApi=UUID.randomUUID();String createBody="{\"id\":\""+createdViaApi+"\",\"title\":\"from msgFlow\",\"type\":\"TASK\"}";
    mvc.perform(post(openCreate).header("X-API-Key",apiKey).contentType(MediaType.APPLICATION_JSON).content(createBody)).andExpect(status().isForbidden());
    var writerResponse=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"writer\",\"scopes\":[\"work-items:write\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String writerKey=com.jayway.jsonpath.JsonPath.read(writerResponse,"$.secret");
    mvc.perform(post(openCreate).header("X-API-Key",writerKey).contentType(MediaType.APPLICATION_JSON).content(createBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(createdViaApi.toString()));
    mvc.perform(post(openCreate).header("X-API-Key",writerKey).contentType(MediaType.APPLICATION_JSON).content(createBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(createdViaApi.toString()));
    mvc.perform(post(openCreate).header("X-API-Key",writerKey).contentType(MediaType.APPLICATION_JSON).content(createBody.replace("from msgFlow","different"))).andExpect(status().isConflict());
    var memberWriter=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"member writer\",\"scopes\":[\"work-items:write\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String memberWriterKey=com.jayway.jsonpath.JsonPath.read(memberWriter,"$.secret");
    mvc.perform(post(openCreate).header("X-API-Key",memberWriterKey).contentType(MediaType.APPLICATION_JSON).content(createBody)).andExpect(status().isForbidden());
    mvc.perform(get(openSearch).param("q","TASK-1").header("X-API-Key",writerKey)).andExpect(status().isForbidden());
    var listed=mvc.perform(get("/api/local-auth/api-keys").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.name == 'msgFlow')].status").value(org.hamcrest.Matchers.hasItem("ACTIVE"))).andReturn().getResponse().getContentAsString();
    assertThat(listed).doesNotContain(apiKey).doesNotContain("keyHash");
    var limitedKey=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"other\",\"scopes\":[\"requirements:read\"],\"validDays\":7}"))
      .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    var openUrl="/api/open/v1/tenants/local-team/projects/project/work-items/"+item;
    String requirementKey=com.jayway.jsonpath.JsonPath.read(limitedKey,"$.secret");
    mvc.perform(get("/api/open/v1/tenants/local-team/projects").header("X-API-Key",requirementKey)).andExpect(status().isOk());
    mvc.perform(get(openSearch).param("q","1").header("X-API-Key",requirementKey)).andExpect(status().isForbidden());
    mvc.perform(get(openUrl).header("X-API-Key",requirementKey)).andExpect(status().isForbidden());
    var requirement=UUID.randomUUID();var reqUrl="/api/v1/tenants/local-team/projects/project/requirements";
    mvc.perform(post(reqUrl).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+requirement+"\",\"title\":\"local requirement\",\"description\":\"details\"}"))
      .andExpect(status().isOk());
    // A member found after the first 500 remains subject to current project access at submission.
    var pagedTask=UUID.randomUUID();String pagedRequirementUrl=reqUrl;var pagedRequirement=requirement;
    String pagedBody="{\"requirementVersion\":1,\"tasks\":[{\"id\":\""+pagedTask+"\",\"title\":\"paged assignee task\",\"planning\":{\"assigneeIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"assigneeSubject\":\""+sparseIds.getLast()+"\",\"startDate\":null,\"dueDate\":null}}]}";
    String pagedTasksUrl=pagedRequirementUrl+"/"+pagedRequirement+"/manual-tasks";
    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"VIEW");
    mvc.perform(post(pagedTasksUrl).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(pagedBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("ASSIGNEE_UNAVAILABLE"));
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast(),"VIEW");
    mvc.perform(post(pagedTasksUrl).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(pagedBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
    String pagedItemUrl="/api/v1/tenants/local-team/projects/project/work-items/"+pagedTask;
    mvc.perform(get(pagedItemUrl).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(sparseIds.getLast()));
    mvc.perform(get(pagedItemUrl+"/requirement-link").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementId").value(pagedRequirement.toString()));
    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=?","local-team","project",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast());
    jdbc.update("DELETE FROM tenant_memberships WHERE tenant_id=? AND issuer=? AND subject_id=?","local-team",LocalSecurityConfiguration.LOCAL_ISSUER,sparseIds.getLast());
    jdbc.update("DELETE FROM local_accounts WHERE id=?",sparseIds.getLast());
    var child=UUID.randomUUID();
    mvc.perform(post(reqUrl+"/"+requirement+"/manual-tasks").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"requirementVersion\":1,\"tasks\":[{\"id\":\""+child+"\",\"title\":\"implement requirement\"}]}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
    mvc.perform(get(url+"/"+child+"/requirement-link").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.link.requirementId").value(requirement.toString()));
    // A decomposition can include individually chosen and batch-selected owners in one request.
    var individual=UUID.randomUUID();var batchFirst=UUID.randomUUID();var batchSecond=UUID.randomUUID();
    String initialPlan="\"assigneeIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"startDate\":null,\"dueDate\":null";
    String batchBody="{\"requirementVersion\":1,\"tasks\":[{\"id\":\""+individual+"\",\"title\":\"接口\",\"planning\":{"+initialPlan+",\"assigneeSubject\":\""+id+"\"}},{\"id\":\""+batchFirst+"\",\"title\":\"前端\",\"planning\":{"+initialPlan+",\"assigneeSubject\":\""+memberId+"\"}},{\"id\":\""+batchSecond+"\",\"title\":\"测试\",\"planning\":{"+initialPlan+",\"assigneeSubject\":\""+memberId+"\"}}]}";
    String batchUrl=reqUrl+"/"+requirement+"/manual-tasks";
    mvc.perform(post(batchUrl).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isForbidden());
    for(int attempt=0;attempt<2;attempt++)mvc.perform(post(batchUrl).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED")).andExpect(jsonPath("$.result[1].outcome").value("LINKED")).andExpect(jsonPath("$.result[2].outcome").value("LINKED"));
    mvc.perform(get(url+"/"+individual).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(id.toString()));
    for(var batchId:java.util.List.of(batchFirst,batchSecond)){
     mvc.perform(get(url+"/"+batchId).header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(memberId));
     mvc.perform(get(url+"/"+batchId+"/requirement-link").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementId").value(requirement.toString()));
    }
    mvc.perform(get(url+"/page").param("unassigned","true").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.id.value == '"+child+"')].id.value").value(org.hamcrest.Matchers.hasItem(child.toString())))
      .andExpect(jsonPath("$.result.items[?(@.id.value == '"+batchFirst+"')].id.value").isEmpty());
    mvc.perform(get(url+"/planned-page").param("unassigned","true").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+batchFirst+"')].item.id.value").isEmpty());
    mvc.perform(get(url+"/page").param("unassigned","true").param("assigneeIssuer",LocalSecurityConfiguration.LOCAL_ISSUER).param("assigneeSubject",memberId).header("Authorization","Bearer "+memberToken)).andExpect(status().isBadRequest());
    var unassignedCsv=mvc.perform(get(url+"/export.csv").param("unassigned","true").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    assertThat(unassignedCsv).contains("implement requirement").doesNotContain(batchFirst.toString());
    var linkedCase=UUID.randomUUID();
    mvc.perform(post(casePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+linkedCase+"\",\"title\":\"acceptance case\",\"steps\":\"verify\",\"expected\":\"pass\",\"requirementId\":\""+requirement+"\",\"requirementVersion\":1}"))
      .andExpect(status().isOk());
    mvc.perform(get(reqUrl+"/"+requirement+"/test-cases").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].id").value(linkedCase.toString()));
    var execution=UUID.randomUUID();
    mvc.perform(post(casePath+"/"+linkedCase+"/executions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+execution+"\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"verified\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.result").value("PASS"));
    mvc.perform(get(casePath+"/"+linkedCase+"/executions").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result[0].id").value(execution.toString()));
    var failure=UUID.randomUUID();var defect=UUID.randomUUID();var association=UUID.randomUUID();var defectPath=url+"/"+defect;
    mvc.perform(post(casePath+"/"+linkedCase+"/executions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+failure+"\",\"caseVersion\":1,\"result\":\"FAIL\",\"notes\":\"reproduced\"}")).andExpect(status().isOk());
    mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+defect+"\",\"title\":\"failed acceptance\",\"type\":\"DEFECT\"}")).andExpect(status().isOk());
    var defectLinks=casePath+"/"+linkedCase+"/executions/"+failure+"/defects";
    mvc.perform(post(defectLinks).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"requestId\":\""+association+"\",\"defectId\":\""+defect+"\"}")).andExpect(status().isOk());
    mvc.perform(get(defectPath+"/test-executions").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].caseId").value(linkedCase.toString())).andExpect(jsonPath("$.result.items[0].result").value("FAIL"));
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+outsider+"\",\"permissions\":[\"VIEW\",\"VERIFY_DEFECT\"],\"expectedRevision\":0}")).andExpect(status().isForbidden());
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+memberId+"\",\"permissions\":[\"VIEW\",\"VERIFY_DEFECT\"],\"expectedRevision\":1}")).andExpect(status().isOk());
    mvc.perform(put(defectPath+"/assignee").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":1,\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+id+"\"}")).andExpect(status().isOk());
    mvc.perform(patch(defectPath+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
    mvc.perform(post(defectPath+"/submit-verification").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":3,\"reviewerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"reviewerSubject\":\""+memberId+"\"}")).andExpect(status().isOk());
    mvc.perform(post(defectPath+"/verification").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":4,\"result\":\"FAIL\",\"notes\":\"still failing\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(id.toString()));
    mvc.perform(get(defectPath+"/acknowledgement").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assignmentVersion").value(5));
    mvc.perform(get(defectPath+"/verification").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].version").value(5)).andExpect(jsonPath("$.result[0].notes").value("still failing"));
    mvc.perform(post(defectPath+"/submit-verification").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":5,\"reviewerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"reviewerSubject\":\""+memberId+"\"}")).andExpect(status().isOk());
    mvc.perform(post(defectPath+"/verification").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"expectedVersion\":6,\"result\":\"PASS\",\"notes\":\"verified\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("DONE"));
    mvc.perform(get(defectPath+"/verification").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.length()").value(2));
    var version=UUID.randomUUID();String versions="/api/v1/tenants/local-team/projects/project/versions";
    mvc.perform(post(versions).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+version+"\",\"name\":\"v1.0\",\"plannedDate\":\"2026-12-31\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
    var milestone=UUID.randomUUID();String milestonePath="/api/v1/tenants/local-team/projects/project/milestones";
    mvc.perform(post(milestonePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+milestone+"\",\"name\":\"release checkpoint\",\"plannedDate\":\"2026-12-30\"}")).andExpect(status().isOk());
    String versionLink=milestonePath+"/"+milestone+"/version",linkRequest=UUID.randomUUID().toString();
    String linkBody="{\"requestId\":\""+linkRequest+"\",\"expectedRevision\":0,\"versionId\":\""+version+"\"}";
    mvc.perform(put(versionLink).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isForbidden());
    mvc.perform(put(versionLink).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.versionId").value(version.toString()));
    mvc.perform(put(versionLink).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isOk());
    mvc.perform(get(versionLink+"/history").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(1));
    mvc.perform(post(milestonePath+"/version-summaries").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[\""+milestone+"\"]}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].versionName").value("v1.0"));
    mvc.perform(put(reqUrl+"/"+requirement+"/target-version").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""+version+"\",\"targetRevision\":1}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(version.toString()));
    // A project manager assigns the release review to a regular member, who responds from personal work.
    var assignment=UUID.randomUUID();String assignments=versions+"/"+version+"/review-assignments",reviewTask="/api/v1/tenants/local-team/projects/project/review-assignments/"+assignment;
    String assignBody="{\"id\":\""+assignment+"\",\"versionRevision\":1,\"reviewerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"reviewerSubject\":\""+memberId+"\",\"instructions\":\"核对发布范围\",\"basis\":\"测试记录\",\"dueDate\":\"2026-12-30\"}";
    mvc.perform(post(assignments).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(assignBody))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.state").value("PENDING"));
    mvc.perform(get("/api/v1/my/release-reviews").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.assignment.id == '"+assignment+"')].assignment.versionName").value(org.hamcrest.Matchers.hasItem("v1.0")));
    String reviewResponse="{\"requestId\":\""+UUID.randomUUID()+"\",\"outcome\":\"APPROVED\",\"rationale\":\"已核对发布范围\"}";
    mvc.perform(post(reviewTask+"/response").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(reviewResponse)).andExpect(status().isForbidden());
    mvc.perform(post(reviewTask+"/response").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(reviewResponse))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.state").value("COMPLETED")).andExpect(jsonPath("$.result.outcome").value("APPROVED"));
    mvc.perform(post(reviewTask+"/response").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(reviewResponse)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/my/release-reviews").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.assignment.id == '"+assignment+"')]").isEmpty());
    mvc.perform(get(versions+"/"+version+"/review-summary").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.pending").value(0)).andExpect(jsonPath("$.result.approved").value(1));
    mvc.perform(get("/api/v1/my/release-reviews/requested-results").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.assignment.id == '"+assignment+"')].assignment.rationale").value(org.hamcrest.Matchers.hasItem("已核对发布范围")));
    mvc.perform(get("/api/v1/my/release-reviews/requested-results").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[?(@.assignment.id == '"+assignment+"')]").isEmpty());
    String disposition="/api/v1/tenants/local-team/projects/project/review-assignments/mine/"+assignment+"/disposition";
    String handling="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":0,\"handled\":true}";
    mvc.perform(post(disposition).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(handling)).andExpect(status().isForbidden());
    mvc.perform(post(disposition).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(handling)).andExpect(status().isOk()).andExpect(jsonPath("$.result.handled").value(true)).andExpect(jsonPath("$.result.revision").value(1));
    mvc.perform(post(disposition).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(handling)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
    mvc.perform(get("/api/v1/my/release-reviews/requested-results").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.assignment.id == '"+assignment+"')].disposition.handled").value(org.hamcrest.Matchers.hasItem(true)));
    mvc.perform(post(versions+"/"+version+"/reviews").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"requestId\":\""+UUID.randomUUID()+"\",\"versionRevision\":1,\"outcome\":\"APPROVED\",\"rationale\":\"test passed\",\"evidence\":\"verified execution\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.outcome").value("APPROVED"));
    var entry=UUID.randomUUID();String time="/api/v1/tenants/local-team/projects/project/time-entries";
    mvc.perform(post(time).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"id\":\""+entry+"\",\"workItemId\":\""+child+"\",\"workDate\":\"2026-12-03\",\"hours\":2,\"activity\":\"研发\",\"description\":\"implementation\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(entry.toString()));
    mvc.perform(get(time).header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result[0].id").value(entry.toString()));
    mvc.perform(get("/api/v1/delivery/baselines").header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].registeredHours").value(2)).andExpect(jsonPath("$.result.items[0].registeredHoursStatus").value("AVAILABLE"));
    // A second review with an old queue revision must not approve the entry twice.
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+memberId+"\",\"permissions\":[\"VIEW\",\"VERIFY_DEFECT\",\"VIEW_PROJECT_TIME\",\"MANAGE_PROJECT_TIME\"],\"expectedRevision\":2}")).andExpect(status().isOk());
    // A manager can resolve the time contributor through the authorized project directory.
    mvc.perform(get(time+"/summary").param("from","2026-12-03").param("to","2026-12-03").header("Authorization","Bearer "+memberToken))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.people[0].actorIssuer").value(LocalSecurityConfiguration.LOCAL_ISSUER))
      .andExpect(jsonPath("$.result.people[0].actorSubject").value(id.toString())).andExpect(jsonPath("$.result.people[0].hours").value(2));
    String contributorNames="/api/v1/tenants/local-team/projects/project/members/local-names",contributorInput="{\"ids\":[\""+id+"\"]}";
    mvc.perform(post(contributorNames).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(contributorInput))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+id+"']").value("local-user"));
    mvc.perform(get(time+"/summary").header("Authorization","Bearer "+guestToken)).andExpect(status().isForbidden());
    mvc.perform(post(contributorNames).header("Authorization","Bearer "+guestToken).contentType(MediaType.APPLICATION_JSON).content(contributorInput)).andExpect(status().isForbidden());
    var secondReviewerResult=mvc.perform(post("/api/v1/tenants/local-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"username\":\"reviewer-two\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String secondReviewerId=com.jayway.jsonpath.JsonPath.read(secondReviewerResult,"$.id");
    var secondLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"reviewer-two\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String secondToken=com.jayway.jsonpath.JsonPath.read(secondLogin,"$.token");
    mvc.perform(put("/api/v1/tenants/local-team/projects/project/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+secondReviewerId+"\",\"permissions\":[\"VIEW\",\"VIEW_PROJECT_TIME\",\"MANAGE_PROJECT_TIME\"],\"expectedRevision\":0}")).andExpect(status().isOk());
    String approval=time+"/"+entry+"/approval",queue="/api/v1/tenants/local-team/projects/project/time-approval-queue";
    mvc.perform(post(approval).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"entryVersion\":1,\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"SUBMIT\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("SUBMITTED"));
    String approvalStates=time+"/approval-states",approvalIds="{\"ids\":[\""+entry+"\"]}";
    mvc.perform(post(approvalStates).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(approvalIds)).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+entry+"'].status").value("SUBMITTED"));
    mvc.perform(post(approvalStates).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(approvalIds)).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+entry+"']").doesNotExist());
    mvc.perform(get("/api/v1/my/time-entries/export").param("projectTenant","local-team").param("projectId","project").param("approvalStatus","SUBMITTED").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(entry.toString()))).andExpect(content().string(org.hamcrest.Matchers.containsString("待审批")));
    mvc.perform(get("/api/v1/my/time-entries/export").param("projectTenant","local-team").param("projectId","project").param("approvalStatus","RETURNED").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(entry.toString()))));
    mvc.perform(get("/api/v1/my/time-entries/export").param("projectTenant","local-team").param("projectId","project").param("approvalStatus","SUBMITTED").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(entry.toString()))));
    mvc.perform(get(queue).header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].entry.id").value(entry.toString()));
    mvc.perform(get(queue).header("Authorization","Bearer "+secondToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].entry.id").value(entry.toString()));
    String review="{\"ownerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"ownerSubject\":\""+id+"\",\"entryVersion\":1,\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"APPROVE\"}";
    mvc.perform(post(approval).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("APPROVED"));
    mvc.perform(post(approvalStates).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(approvalIds)).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+entry+"'].status").value("APPROVED"));
    mvc.perform(post(approval).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isOk());
    String staleReview="{\"ownerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"ownerSubject\":\""+id+"\",\"entryVersion\":1,\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"APPROVE\"}";
    mvc.perform(post(approval).header("Authorization","Bearer "+secondToken).contentType(MediaType.APPLICATION_JSON).content(staleReview)).andExpect(status().isConflict());
    mvc.perform(get(queue).header("Authorization","Bearer "+secondToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
    String revokeReview="{\"ownerIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"ownerSubject\":\""+id+"\",\"entryVersion\":1,\"expectedRevision\":2,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"REVOKE\",\"reason\":\"请补充交付说明\"}";
    mvc.perform(post(approval).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(revokeReview)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("RETURNED"));
    mvc.perform(post(approvalStates).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(approvalIds)).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+entry+"'].returnReason").value("请补充交付说明"));
    mvc.perform(post(approvalStates).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content(approvalIds)).andExpect(status().isOk()).andExpect(jsonPath("$.result.['"+entry+"']").doesNotExist());
    mvc.perform(post(versions+"/"+version+"/transition").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":1,\"target\":\"RELEASED\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("RELEASED"));
    var openRequirement="/api/open/v1/tenants/local-team/projects/project/requirements/"+requirement;
    var openRequirementSearch="/api/open/v1/tenants/local-team/projects/project/requirements/search";
    mvc.perform(get(openRequirementSearch).param("q","REQ-1").header("X-API-Key",requirementKey)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].id").value(requirement.toString())).andExpect(jsonPath("$.result.items[0].code").value("REQ-00001"));
    mvc.perform(get(openRequirementSearch).param("q","1").header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get(openRequirement).header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get(openRequirement).header("X-API-Key",requirementKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("local requirement"));
    String openRequirementCreate="/api/open/v1/tenants/local-team/projects/project/requirements";
    var openRequirementId=UUID.randomUUID();String openRequirementBody="{\"id\":\""+openRequirementId+"\",\"title\":\"external requirement\",\"description\":\"requested outcome\"}";
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementKey).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody)).andExpect(status().isForbidden());
    var requirementWriterResponse=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"requirement writer\",\"scopes\":[\"requirements:write\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String requirementWriter=com.jayway.jsonpath.JsonPath.read(requirementWriterResponse,"$.secret");String requirementWriterId=com.jayway.jsonpath.JsonPath.read(requirementWriterResponse,"$.id");
    mvc.perform(post(openRequirement+"/discussion-link-access").header("X-API-Key",requirementKey)).andExpect(status().isForbidden());
    mvc.perform(post(openRequirement+"/discussion-link-access").header("X-API-Key",requirementWriter)).andExpect(status().isNoContent());
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementWriter).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(openRequirementId.toString()));
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementWriter).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1));
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementWriter).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody.replace("requested outcome","different"))).andExpect(status().isConflict());
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementWriter).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"missing id\",\"description\":\"x\"}")).andExpect(status().isBadRequest());
    var memberReqKey=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"member requirement writer\",\"scopes\":[\"requirements:write\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String memberRequirementWriter=com.jayway.jsonpath.JsonPath.read(memberReqKey,"$.secret");
    mvc.perform(post(openRequirement+"/discussion-link-access").header("X-API-Key",memberRequirementWriter)).andExpect(status().isForbidden());
    mvc.perform(post(openRequirementCreate).header("X-API-Key",memberRequirementWriter).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody)).andExpect(status().isForbidden());
    mvc.perform(delete("/api/local-auth/api-keys/"+requirementWriterId).header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(post(openRequirement+"/discussion-link-access").header("X-API-Key",requirementWriter)).andExpect(status().isUnauthorized());
    mvc.perform(post(openRequirementCreate).header("X-API-Key",requirementWriter).contentType(MediaType.APPLICATION_JSON).content(openRequirementBody)).andExpect(status().isUnauthorized());
    mvc.perform(get(openUrl).header("X-API-Key",apiKey)).andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("local task"));
    mvc.perform(post(openUrl).header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get(openUrl).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action='VIEW'",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString());
    mvc.perform(get("/api/open/v1/tenants/local-team/projects").header("X-API-Key",apiKey)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items.length()").value(0));
    mvc.perform(get(openRequirementSearch).param("q","1").header("X-API-Key",requirementKey)).andExpect(status().isForbidden());
    mvc.perform(get(openCases+"/search").param("q","1").header("X-API-Key",caseKey)).andExpect(status().isForbidden());
    mvc.perform(get(openSearch).param("q","1").header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get(openUrl).header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"project",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),"VIEW");
    mvc.perform(get("/api/open/v1/tenants/other/projects/project/work-items/"+item).header("X-API-Key",apiKey)).andExpect(status().isForbidden());
    mvc.perform(get(url+"/"+item).header("X-API-Key",apiKey)).andExpect(status().isUnauthorized());
    mvc.perform(delete("/api/local-auth/api-keys/"+keyId).header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(get("/api/open/v1/tenants").header("X-API-Key",apiKey)).andExpect(status().isUnauthorized());
    mvc.perform(get(openUrl).header("X-API-Key",apiKey)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/tenants/other/projects/project/work-items/"+item).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
    var anotherLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"developer\",\"password\":\"DevFlow-test-2026\"}"))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String secondMemberToken=com.jayway.jsonpath.JsonPath.read(anotherLogin,"$.token");
    var memberKeyResponse=mvc.perform(post("/api/local-auth/api-keys").header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON)
      .content("{\"name\":\"member key\",\"scopes\":[\"work-items:read\"],\"validDays\":7}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String memberKey=com.jayway.jsonpath.JsonPath.read(memberKeyResponse,"$.secret");
    var change="/api/local-auth/password";
    mvc.perform(post(change).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"wrong-password-123\",\"newPassword\":\"NewPassword-2027\"}"))
      .andExpect(status().isBadRequest());
    mvc.perform(post(change).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"DevFlow-test-2026\",\"newPassword\":\"abcdefghijkl\"}"))
      .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/my/tenants").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk());
    mvc.perform(post(change).header("Authorization","Bearer "+memberToken).contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"DevFlow-test-2026\",\"newPassword\":\"NewPassword-2027\"}"))
      .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/my/tenants").header("Authorization","Bearer "+memberToken)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/my/tenants").header("Authorization","Bearer "+secondMemberToken)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/open/v1/tenants").header("X-API-Key",memberKey)).andExpect(status().isOk());
    mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"developer\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isUnauthorized());
    var relogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"developer\",\"password\":\"NewPassword-2027\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String refreshedMemberToken=com.jayway.jsonpath.JsonPath.read(relogin,"$.token");
    var memberDirectory="/api/v1/tenants/local-team/local-members";
    mvc.perform(get(memberDirectory).header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.items[?(@.username == 'developer')].status").value(org.hamcrest.Matchers.contains("ACTIVE")))
      .andExpect(jsonPath("$.items[?(@.username == 'developer')].displayName").value(org.hamcrest.Matchers.contains("林晓")));
    mvc.perform(get(memberDirectory).header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isForbidden());
    mvc.perform(post(memberDirectory+"/"+id+"/suspend").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(post(memberDirectory+"/"+memberId+"/suspend").header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isForbidden());
    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)","guest-home",LocalSecurityConfiguration.LOCAL_ISSUER,memberId,"ACTIVE");
    mvc.perform(post(memberDirectory+"/"+memberId+"/suspend").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(get(memberDirectory+"/lookup").param("username","developer").header("Authorization","Bearer "+token))
      .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("SUSPENDED"));
    mvc.perform(post(memberDirectory+"/"+memberId+"/suspend").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isForbidden());
    mvc.perform(get("/api/open/v1/tenants/local-team/projects").header("X-API-Key",memberKey)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/my/tenants").header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isOk())
      .andExpect(jsonPath("$.result.items[0].id.value").value("guest-home")).andExpect(jsonPath("$.result.items.length()").value(1));
    mvc.perform(get(memberDirectory).header("Authorization","Bearer "+token)).andExpect(status().isOk())
      .andExpect(jsonPath("$.items[?(@.username == 'developer')].status").value(org.hamcrest.Matchers.contains("SUSPENDED")));
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tenant_membership_events WHERE tenant_id=? AND subject_id=? AND action='SUSPENDED'",Integer.class,"local-team",memberId)).isEqualTo(1);
    mvc.perform(post(memberDirectory+"/"+memberId+"/restore").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(post(memberDirectory+"/"+memberId+"/restore").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isOk());
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tenant_membership_events WHERE tenant_id=? AND subject_id=? AND action='RESTORED'",Integer.class,"local-team",memberId)).isEqualTo(1);
    // A requirement change can be reflected in a new case revision without moving existing plan items.
    var versionedRequirement=UUID.randomUUID();var versionedCase=UUID.randomUUID();var pinnedPlan=UUID.randomUUID();
    mvc.perform(post(reqUrl).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+versionedRequirement+"\",\"title\":\"Versioned requirement\",\"description\":\"initial\"}")).andExpect(status().isOk());
    mvc.perform(post(casePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+versionedCase+"\",\"title\":\"Pinned case\",\"steps\":\"original steps\",\"expected\":\"original expected\",\"requirementId\":\""+versionedRequirement+"\",\"requirementVersion\":1}")).andExpect(status().isOk());
    mvc.perform(post(casePath+"/plans").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+pinnedPlan+"\",\"title\":\"Pinned plan\"}")).andExpect(status().isOk());
    mvc.perform(post(casePath+"/plans/"+pinnedPlan+"/cases").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"caseId\":\""+versionedCase+"\",\"caseVersion\":1,\"expectedVersion\":1}")).andExpect(status().isOk());
    var versionedTask=UUID.randomUUID();
    mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+versionedTask+"\",\"title\":\"linked task\"}")).andExpect(status().isOk());
    mvc.perform(put(url+"/"+versionedTask+"/requirement-link").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"requirementId\":\""+versionedRequirement+"\",\"requirementVersion\":1}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
    mvc.perform(put(reqUrl+"/"+versionedRequirement).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"title\":\"Versioned requirement\",\"description\":\"updated\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
    var taskLinkBody="{\"expectedVersion\":2,\"requirementId\":\""+versionedRequirement+"\",\"requirementVersion\":2}";
    mvc.perform(put(url+"/"+versionedTask+"/requirement-link").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(taskLinkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3)).andExpect(jsonPath("$.result.title").value("linked task"));
    mvc.perform(put(url+"/"+versionedTask+"/requirement-link").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(taskLinkBody)).andExpect(status().isConflict());
    mvc.perform(get(url+"/"+versionedTask+"/requirement-link").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementVersion").value(2));

    String reviseCase="{\"expectedVersion\":1,\"title\":\"Pinned case\",\"steps\":\"original steps\",\"expected\":\"original expected\",\"requirementId\":\""+versionedRequirement+"\",\"requirementVersion\":2}";
    mvc.perform(put(casePath+"/"+versionedCase).header("Authorization","Bearer "+refreshedMemberToken).contentType(MediaType.APPLICATION_JSON).content(reviseCase)).andExpect(status().isForbidden());
    mvc.perform(put(casePath+"/"+versionedCase).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(reviseCase)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2)).andExpect(jsonPath("$.result.steps").value("original steps")).andExpect(jsonPath("$.result.requirementVersion").value(2));
    mvc.perform(put(casePath+"/"+versionedCase).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(reviseCase)).andExpect(status().isConflict());
    mvc.perform(get(casePath+"/plans/"+pinnedPlan+"/cases").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].caseVersion").value(1));
    var upgradePath=casePath+"/plans/"+pinnedPlan+"/cases/"+versionedCase+"/version";
    var upgradeBody="{\"previousCaseVersion\":1,\"newCaseVersion\":2,\"expectedVersion\":2}";
    mvc.perform(put(upgradePath).header("Authorization","Bearer "+refreshedMemberToken).contentType(MediaType.APPLICATION_JSON).content(upgradeBody)).andExpect(status().isForbidden());
    mvc.perform(put(upgradePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(upgradeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
    mvc.perform(put(upgradePath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(upgradeBody)).andExpect(status().isConflict());
    mvc.perform(get(casePath+"/plans/"+pinnedPlan+"/cases").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].caseVersion").value(2));
    // Custom fields use project permissions and keep independently versioned value history.
    var fieldId=UUID.randomUUID();var fieldRoot="/api/v1/tenants/local-team/projects/project/work-item-custom-fields";var fieldValue=url+"/"+versionedTask+"/custom-fields/"+fieldId;var fieldRequest=UUID.randomUUID();
    String fieldBody="{\"id\":\""+fieldId+"\",\"name\":\"Customer ref\",\"type\":\"TEXT\"}";
    mvc.perform(post(fieldRoot).header("Authorization","Bearer "+refreshedMemberToken).contentType(MediaType.APPLICATION_JSON).content(fieldBody)).andExpect(status().isForbidden());
    mvc.perform(post(fieldRoot).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(fieldBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
    String valueBody="{\"expectedRevision\":0,\"fieldRevision\":1,\"requestId\":\""+fieldRequest+"\",\"value\":\"C-12\"}";
    mvc.perform(put(fieldValue).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(valueBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
    mvc.perform(put(fieldValue).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(valueBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.value").value("C-12"));
    mvc.perform(get(fieldValue+"/history").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].newValue").value("C-12"));
    mvc.perform(put(fieldRoot+"/"+fieldId).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"name\":\"Customer ref\",\"enabled\":false}")).andExpect(status().isOk());
    mvc.perform(get(fieldRoot+"/"+fieldId+"/history").header("Authorization","Bearer "+token).param("limit","1")).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].enabled").value(false)).andExpect(jsonPath("$.result.nextBefore").value(2));
    mvc.perform(get(fieldRoot+"/"+fieldId+"/history").header("Authorization","Bearer "+refreshedMemberToken)).andExpect(status().isForbidden());
    mvc.perform(get(url+"/"+versionedTask+"/custom-fields").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].value").value("C-12"));
    var selectId=UUID.randomUUID();var selectPath=url+"/"+versionedTask+"/custom-fields/"+selectId;
    mvc.perform(post(fieldRoot).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+selectId+"\",\"name\":\"Source\",\"type\":\"SELECT\",\"options\":[\"Client\",\"Internal\"]}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.options[0]").value("Client"));
    mvc.perform(put(selectPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":0,\"fieldRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"value\":\"Client\"}")).andExpect(status().isOk());
    mvc.perform(put(fieldRoot+"/"+selectId).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"name\":\"Source\",\"enabled\":true,\"options\":[\"Internal\"]}")).andExpect(status().isOk());
    mvc.perform(get(selectPath+"/history").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].newValue").value("Client"));
    mvc.perform(get(url+"/planned-page").param("customFieldId",selectId.toString()).param("customFieldValue","Client").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(versionedTask.toString()));
    mvc.perform(get(url+"/planned-page").param("customFieldId",selectId.toString()).header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(get(url+"/export.csv").param("customFieldId",selectId.toString()).param("customFieldValue","Client").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(versionedTask.toString())));
    mvc.perform(get(url+"/export.csv").param("customFieldId",selectId.toString()).param("customFieldValue","Client").param("exportField",fieldId.toString(),selectId.toString()).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("自定义：Customer ref"))).andExpect(content().string(org.hamcrest.Matchers.containsString("\"C-12\",\"Client\"")));
    // Numeric custom fields compare values rather than their textual formatting in both lists and exports.
    var numberId=UUID.randomUUID();
    mvc.perform(post(fieldRoot).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+numberId+"\",\"name\":\"Estimate score\",\"type\":\"NUMBER\"}")).andExpect(status().isOk());
    mvc.perform(put(url+"/"+versionedTask+"/custom-fields/"+numberId).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":0,\"fieldRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"value\":\"-1.5000\"}")).andExpect(status().isOk());
    mvc.perform(get(url+"/planned-page").param("customFieldId",numberId.toString()).param("customFieldValue","-01.5").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(versionedTask.toString()));
    mvc.perform(get(url+"/export.csv").param("customFieldId",numberId.toString()).param("customFieldValue","-1.50").param("exportField",numberId.toString()).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(versionedTask.toString())));
    mvc.perform(get(url+"/planned-page").param("customFieldId",numberId.toString()).param("customFieldValue","-1.5x").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items").isEmpty());
    var missingNumberTask=UUID.randomUUID();var clearedNumberTask=UUID.randomUUID();
    for(var candidate:List.of(missingNumberTask,clearedNumberTask))mvc.perform(post(url).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+candidate+"\",\"title\":\"Missing estimate\"}")).andExpect(status().isOk());
    String clearedPath=url+"/"+clearedNumberTask+"/custom-fields/"+numberId;
    mvc.perform(put(clearedPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":0,\"fieldRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"value\":\"2\"}")).andExpect(status().isOk());
    mvc.perform(put(clearedPath).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"fieldRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"value\":null}")).andExpect(status().isOk());
    mvc.perform(get(url+"/planned-page").param("customFieldId",numberId.toString()).param("customFieldEmpty","true").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].item.id.value",org.hamcrest.Matchers.hasItems(missingNumberTask.toString(),clearedNumberTask.toString()))).andExpect(jsonPath("$.result.items[*].item.id.value",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(versionedTask.toString()))));
    mvc.perform(get(url+"/export.csv").param("customFieldId",numberId.toString()).param("customFieldEmpty","true").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(missingNumberTask.toString()))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(versionedTask.toString()))));
    mvc.perform(get(url+"/planned-page").param("customFieldEmpty","true").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(get(url+"/planned-page").param("customFieldId",numberId.toString()).param("customFieldEmpty","true").param("customFieldValue","2").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(get(url+"/planned-page").param("customFieldId",UUID.randomUUID().toString()).param("customFieldEmpty","true").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items").isEmpty());
    mvc.perform(get(url+"/export.csv").param("exportField",UUID.randomUUID().toString()).header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
    mvc.perform(post("/api/local-auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
    mvc.perform(get(url+"/"+item).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
   });
 }
}
