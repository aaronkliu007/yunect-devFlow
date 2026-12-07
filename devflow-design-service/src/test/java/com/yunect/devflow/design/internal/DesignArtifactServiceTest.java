package com.yunect.devflow.design.internal;
import java.util.List;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class DesignArtifactServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("design_test").withUsername("design_test").withPassword("test_password");
 @Test void searchesOnlyCurrentArtifactTitlesWithinAuthorizedProject() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());DesignArtifactSchemaMigrator.migrate(ds);var user=new SubjectRef("issuer","artifact-search",true);var tenant=new TenantId("artifact-search");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(user,other,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var service=new DesignArtifactService(ds,access,(a,p,id,v)->{});var requirement=UUID.randomUUID();var first=UUID.fromString("10000000-0000-0000-0000-000000000001");var second=UUID.fromString("10000000-0000-0000-0000-000000000002");service.create(actor,project,first,requirement,1,"登录100%原型","https://example.com/private","秘密说明");service.create(actor,project,second,requirement,1,"旧设计","https://example.com/v1","");service.revise(actor,project,second,1,requirement,1,"登录交互设计","https://example.com/v2","");service.create(actor,other,UUID.randomUUID(),requirement,1,"登录外部项目","https://example.com","");var number=service.publicNumber(actor,project,first);assertTrue(service.searchArtifacts(actor,project,null,10,"DESIGN-000000"+number).items().stream().anyMatch(hit->hit.id().equals(first)));assertTrue(service.searchArtifacts(actor,project,null,10,"000000"+number).items().stream().anyMatch(hit->hit.id().equals(first)));assertEquals(number,service.publicNumbers(actor,project,List.of(first)).get(first));assertTrue(service.publicNumbers(actor,other,List.of(first)).isEmpty());assertTrue(service.searchArtifacts(actor,project,null,10,"DESIGN-"+number).items().stream().anyMatch(hit->hit.id().equals(first)));assertTrue(service.searchArtifacts(actor,other,null,10,"DESIGN-"+number).items().isEmpty());var page=service.searchArtifacts(actor,project,null,1,"登录");assertEquals(first,page.items().getFirst().id());assertEquals(first,page.nextCursor());var next=service.searchArtifacts(actor,project,page.nextCursor(),1,"登录");assertEquals(second,next.items().getFirst().id());assertEquals(2,next.items().getFirst().version());assertEquals(requirement,next.items().getFirst().requirementId());assertNull(next.nextCursor());assertEquals(1,service.searchArtifacts(actor,project,null,10,"100%").items().size());assertTrue(service.searchArtifacts(actor,project,null,10,"_").items().isEmpty());assertThrows(IllegalArgumentException.class,()->service.searchArtifacts(actor,project,null,10," "));access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.searchArtifacts(actor,project,null,10,"登录"));
 }
 @Test void preservesVersionedReferencesAndProjectPermissions() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());DesignArtifactSchemaMigrator.migrate(ds);
  var subject=new SubjectRef("issuer","designer",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var context=new TrustedRequestContext(subject,tenant,"req");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));
  var requirement=UUID.randomUUID();var service=new DesignArtifactService(ds,access,(a,p,id,version)->{if(!id.equals(requirement) || version!=2)throw new IllegalArgumentException("unavailable requirement");});
  var id=UUID.randomUUID();var first=service.create(context,project,id,requirement,2,"登录原型","https://design.example.com/v1","初版");
  assertEquals(1,first.version());assertEquals(first,service.create(context,project,id,requirement,2,"登录原型","https://design.example.com/v1","初版"));
  assertThrows(RuntimeException.class,()->service.create(context,project,id,requirement,2,"不同","https://design.example.com/v1","初版"));
  assertThrows(IllegalArgumentException.class,()->service.create(context,project,UUID.randomUUID(),requirement,2,"非法","javascript:alert(1)",""));
  assertThrows(IllegalArgumentException.class,()->service.create(context,project,UUID.randomUUID(),requirement,1,"非法","https://design.example.com",""));
  var second=service.revise(context,project,id,1,requirement,2,"登录原型","https://design.example.com/v2","修订");assertEquals(2,second.version());
  assertThrows(RuntimeException.class,()->service.revise(context,project,id,1,requirement,2,"冲突","https://design.example.com",""));
  assertEquals(first,service.get(context,project,id,1));assertEquals(2,service.history(context,project,id,null,10).items().size());
  var h1=service.history(context,project,id,null,1);var h2=service.history(context,project,id,h1.nextCursor(),1);assertEquals(2,h1.items().getFirst().version());assertEquals(1,h2.items().getFirst().version());assertNull(h2.nextCursor());
  assertEquals(1,service.forRequirement(context,project,requirement,null,10).items().size());
  service.create(context,project,UUID.randomUUID(),requirement,2,"更多","https://example.com/2","");var p1=service.forRequirement(context,project,requirement,null,1);var p2=service.forRequirement(context,project,requirement,p1.nextCursor(),1);assertNotEquals(p1.items().getFirst().id(),p2.items().getFirst().id());assertNull(p2.nextCursor());
  assertThrows(ProjectAccessDeniedException.class,()->service.forRequirement(context,new ProjectRef(tenant,"other"),requirement,null,10));
  access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->service.get(context,project,id,1));
 }
 @Test void designReviewPinsArtifactVersionAndOnlyTheReviewerCanConclude() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());DesignArtifactSchemaMigrator.migrate(ds);
  var manager=new SubjectRef("issuer","design-manager",true);var reviewer=new SubjectRef("issuer","design-reviewer",true);var other=new SubjectRef("issuer","other",true);
  var tenant=new TenantId("review");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(manager,tenant,"m");var reviewerContext=new TrustedRequestContext(reviewer,tenant,"r");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(reviewer,project,Set.of(ProjectAction.VIEW));access.grant(other,project,Set.of(ProjectAction.VIEW));
  var service=new DesignArtifactService(ds,access,(a,p,id,v)->{},(s,p)->s.equals(reviewer));var req=UUID.randomUUID();var artifact=UUID.randomUUID();service.create(actor,project,artifact,req,1,"原型","https://example.com/v1","");
  var reviewId=UUID.randomUUID();var review=service.requestReview(actor,project,artifact,reviewId,1,reviewer);assertEquals("PENDING",review.status());assertEquals(review,service.requestReview(actor,project,artifact,reviewId,1,reviewer));
  service.revise(actor,project,artifact,1,req,1,"原型","https://example.com/v2","");assertEquals(1,service.myReviews(reviewerContext,project,null,10).items().getFirst().artifactVersion());
  assertThrows(ProjectAccessDeniedException.class,()->service.submitReview(new TrustedRequestContext(other,tenant,"o"),project,reviewId,UUID.randomUUID(),"APPROVED",""));
  assertThrows(IllegalArgumentException.class,()->service.submitReview(reviewerContext,project,reviewId,UUID.randomUUID(),"CHANGES_REQUESTED",""));
  var request=UUID.randomUUID();var completed=service.submitReview(reviewerContext,project,reviewId,request,"CHANGES_REQUESTED","请调整流程");assertEquals("COMPLETED",completed.status());assertEquals(completed,service.submitReview(reviewerContext,project,reviewId,request,"CHANGES_REQUESTED","请调整流程"));
  assertThrows(DesignArtifactConflictException.class,()->service.submitReview(reviewerContext,project,reviewId,request,"APPROVED",""));assertTrue(service.myReviews(reviewerContext,project,null,10).items().isEmpty());assertEquals("请调整流程",service.reviewHistory(actor,project,artifact,null,10).items().getFirst().notes());
  access.revoke(reviewer,project);assertThrows(ProjectAccessDeniedException.class,()->service.myReviews(reviewerContext,project,null,10));assertThrows(ProjectAccessDeniedException.class,()->service.submitReview(reviewerContext,project,reviewId,request,"CHANGES_REQUESTED","请调整流程"));
 }
 @Test void managersCanCancelOrTransferPendingReviewsWithAuditAndIdempotency() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());DesignArtifactSchemaMigrator.migrate(ds);
  var manager=new SubjectRef("issuer","manager2",true);var first=new SubjectRef("issuer","reviewer1",true);var second=new SubjectRef("issuer","reviewer2",true);var tenant=new TenantId("handover");var project=new ProjectRef(tenant,"p");var actor=new TrustedRequestContext(manager,tenant,"m");var one=new TrustedRequestContext(first,tenant,"1");var two=new TrustedRequestContext(second,tenant,"2");
  var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(first,project,Set.of(ProjectAction.VIEW));access.grant(second,project,Set.of(ProjectAction.VIEW));
  var service=new DesignArtifactService(ds,access,(a,p,id,v)->{},(s,p)->s.equals(first)||s.equals(second));var artifact=UUID.randomUUID();service.create(actor,project,artifact,UUID.randomUUID(),1,"原型","https://example.com/v1","");var review=UUID.randomUUID();service.requestReview(actor,project,artifact,review,1,first);
  var request=UUID.randomUUID();var transferred=service.transferReview(actor,project,review,request,second,"人员变动");assertEquals("reviewer2",transferred.reviewerSubject());assertEquals(transferred,service.transferReview(actor,project,review,request,second,"人员变动"));assertTrue(service.myReviews(one,project,null,10).items().isEmpty());assertEquals(review,service.myReviews(two,project,null,10).items().getFirst().id());assertThrows(ProjectAccessDeniedException.class,()->service.submitReview(one,project,review,UUID.randomUUID(),"APPROVED",""));
  assertThrows(DesignArtifactConflictException.class,()->service.transferReview(actor,project,review,request,second,"其他原因"));assertThrows(ProjectAccessDeniedException.class,()->service.cancelReview(two,project,review,UUID.randomUUID(),"无权取消"));assertThrows(IllegalArgumentException.class,()->service.cancelReview(actor,project,review,UUID.randomUUID(),"  "));
  assertThrows(ProjectAccessDeniedException.class,()->service.transferReview(two,project,review,UUID.randomUUID(),new SubjectRef("issuer","nonmember",true),"无权交接"));
  var cancel=UUID.randomUUID();assertEquals("CANCELLED",service.cancelReview(actor,project,review,cancel,"不再需要").status());assertEquals("CANCELLED",service.cancelReview(actor,project,review,cancel,"不再需要").status());assertTrue(service.myReviews(two,project,null,10).items().isEmpty());assertThrows(DesignArtifactConflictException.class,()->service.submitReview(two,project,review,UUID.randomUUID(),"APPROVED",""));assertEquals(2,service.reviewActions(actor,project,review).size());
 }
}
