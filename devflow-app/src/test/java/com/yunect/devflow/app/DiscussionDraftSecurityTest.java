package com.yunect.devflow.app;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.DiscussionDrafts;
import com.yunect.devflow.workitem.api.DiscussionDraftCompletion;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.internal.JdbcDiscussionDrafts;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.yunect.foundation.oidc.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DiscussionDraftSecurityTest {
    static final String ISSUER="https://identity.example.test";
    static final UUID ID=UUID.fromString("48ce90ea-6206-46a6-b00a-a2c7356a9046");
    static final RSAKey KEY=key();
    static final AtomicBoolean active=new AtomicBoolean(true),available=new AtomicBoolean(true);
    static final AtomicBoolean completed=new AtomicBoolean(false);
    static RSAKey key(){try{return new RSAKeyGenerator(2048).keyID("key").generate();}catch(Exception e){throw new IllegalStateException(e);}}

    @Test void onlineSessionAndCurrentPermissionsProtectEveryDraftOperation() throws Exception {
        active.set(true);available.set(true);completed.set(false);
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(FoundationOidcAutoConfiguration.class))
          .withUserConfiguration(Fixture.class).withPropertyValues("devflow.discussion-draft.enabled=true", "yun.oidc.mode=resource-server",
            "yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+ISSUER+"/jwks")
          .run(context->{
            assertNull(context.getStartupFailure());
            var grants=context.getBean(InMemoryProjectAccessService.class);var project=new ProjectRef(new TenantId("tenant"),"project");
            var alice=new SubjectRef(ISSUER,"alice",true);var bob=new SubjectRef(ISSUER,"bob",true);
            grants.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
            grants.grant(bob,project,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
            grants.grant(alice,new ProjectRef(new TenantId("other"),"project"),Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM));
            var mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
            String path="/api/v1/tenants/tenant/projects/project/discussion-drafts/"+ID;
            String body="{\"text\":\"private discussion\",\"conversationId\":\"room\",\"messageIds\":[\"m1\"]}";
            String aliceToken=token("alice","devflow","session-a");
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(put(path).header("Authorization","Bearer "+token("alice","msgflow","session-a")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
            mvc.perform(put(path).header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\",\"conversationId\":\"room\",\"messageIds\":[null]}")).andExpect(status().isBadRequest()).andExpect(content().string(""));
            mvc.perform(put(path).header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
            mvc.perform(put(path).header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content(body.replace("private discussion","changed"))).andExpect(status().isConflict()).andExpect(content().string(""));
            mvc.perform(get(path).header("Authorization","Bearer "+aliceToken)).andExpect(status().isOk()).andExpect(jsonPath("$.text").value("private discussion")).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
            mvc.perform(get(path+"/completion").header("Authorization","Bearer "+aliceToken)).andExpect(status().isNotFound()).andExpect(content().string(""));
            mvc.perform(get(path).header("Authorization","Bearer "+token("bob","devflow","session-a"))).andExpect(status().isNotFound()).andExpect(content().string(""));
            mvc.perform(get(path).header("Authorization","Bearer "+token("alice","devflow","session-b"))).andExpect(status().isNotFound()).andExpect(content().string(""));
            mvc.perform(get(path).header("Authorization","Bearer "+token("alice","devflow",null))).andExpect(status().isUnauthorized()).andExpect(content().string(""));
            mvc.perform(put(path.replace("tenants/tenant/","tenants/other/")).header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden()).andExpect(content().string(""));
            String confirmation="{\"title\":\"任务\",\"type\":\"TASK\",\"description\":\"整理内容\"}";
            mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content(confirmation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.workItemId").value(ID.toString())).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
            completed.set(true);
            mvc.perform(get(path+"/completion").header("Authorization","Bearer "+aliceToken)).andExpect(status().isOk())
                .andExpect(jsonPath("$.workItemId").value(ID.toString())).andExpect(jsonPath("$.conversationId").value("room")).andExpect(jsonPath("$.messageIds[0]").value("m1"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private discussion")))).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
            mvc.perform(get(path+"/completion").header("Authorization","Bearer "+token("alice","devflow","session-b"))).andExpect(status().isOk()).andExpect(jsonPath("$.workItemId").value(ID.toString()));
            mvc.perform(get(path+"/completion").header("Authorization","Bearer "+token("bob","devflow","session-a"))).andExpect(status().isNotFound());
            active.set(false);mvc.perform(get(path).header("Authorization","Bearer "+aliceToken)).andExpect(status().isUnauthorized()).andExpect(content().string(""));
            mvc.perform(post(path+"/confirm").header("Authorization","Bearer "+aliceToken).contentType(MediaType.APPLICATION_JSON).content(confirmation)).andExpect(status().isUnauthorized());
            active.set(true);available.set(false);mvc.perform(get(path).header("Authorization","Bearer "+aliceToken)).andExpect(status().isServiceUnavailable()).andExpect(content().string(""));
            available.set(true);grants.revoke(alice,project);
            mvc.perform(get(path).header("Authorization","Bearer "+aliceToken)).andExpect(status().isForbidden()).andExpect(content().string(""));
          });
    }
    static String token(String subject,String audience,String sid)throws Exception {
        var now=Instant.now();var claims=new JWTClaimsSet.Builder().issuer(ISSUER).subject(subject).audience(audience).claim("tenant_id","tenant").claim("sid",sid).claim("client_id","client").jwtID(UUID.randomUUID().toString()).issueTime(Date.from(now.minusSeconds(1))).expirationTime(Date.from(now.plusSeconds(120))).build();
        var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID("key").build(),claims);jwt.sign(new RSASSASigner(KEY));return jwt.serialize();
    }
    @Configuration(proxyBeanMethods=false) @EnableWebMvc @Import({DiscussionDraftController.class,WorkItemExceptionHandler.class}) static class Fixture {
        @Bean TrustedOidcTransport transport(){
            var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();
            server.expect(manyTimes(),requestTo(ISSUER+"/jwks")).andRespond(withSuccess(new JWKSet(KEY.toPublicJWK()).toString(),MediaType.APPLICATION_JSON));
            server.expect(manyTimes(),requestTo(ISSUER+"/introspect")).andRespond(request->{
                if(!available.get())return withServerError().createResponse(request);
                if(!active.get())return withSuccess("{\"active\":false}",MediaType.APPLICATION_JSON).createResponse(request);
                String form=((MockClientHttpRequest)request).getBodyAsString();String raw=Arrays.stream(form.split("&")).filter(x->x.startsWith("token=")).findFirst().orElseThrow().substring(6);
                try {String sub=SignedJWT.parse(java.net.URLDecoder.decode(raw,java.nio.charset.StandardCharsets.UTF_8)).getJWTClaimsSet().getSubject();return withSuccess("{\"active\":true,\"sub\":\""+sub+"\"}",MediaType.APPLICATION_JSON).createResponse(request);}catch(java.text.ParseException ex){throw new java.io.IOException(ex);}
            });
            var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);return transport;
        }
        @Bean DraftLiveVerifier live(@Qualifier("foundationOidcJwtDecoder") JwtDecoder decoder,TrustedOidcTransport transport){
            return new DraftLiveVerifier(OidcLiveIntrospection.decoder(decoder,URI.create(ISSUER+"/introspect"),"id","secret",transport.restTemplate()));
        }
        @Bean InMemoryProjectAccessService permissions(){return new InMemoryProjectAccessService(new TenantBoundaryGuard());}
        @Bean ProjectContextFactory contexts(){
            TenantRegistryPort tenants=id->Optional.of(new TenantRecord(id,"test",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));
            TenantMembershipPort members=(subject,tenant)->Set.of("tenant","other").contains(tenant.value());
            return new ProjectContextFactory(new OidcContextFactory(tenants,members),(subject,project,action)->false);
        }
        @Bean DataSource dataSource(){var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1","sa","");new ResourceDatabasePopulator(new ClassPathResource("db/discussion-draft/h2/V1__discussion_draft.sql")).execute(ds);return ds;}
        @Bean DiscussionDrafts drafts(DataSource ds,InMemoryProjectAccessService access){return new JdbcDiscussionDrafts(ds,access,Clock.systemUTC());}
        @Bean DiscussionDraftCompletion completion(){var service=mock(DiscussionDraftCompletion.class);when(service.confirm(any(),any(),any(),any(),any(),any(),any())).thenReturn(new WorkItemId(ID));when(service.find(any(),any(),any(),any())).thenAnswer(call->completed.get()?Optional.of(new WorkItemId(ID)):Optional.empty());when(service.recover(any(),any(),any())).thenAnswer(call->{TrustedRequestContext actor=call.getArgument(0);return completed.get()&&actor.subject().subject().equals("alice")?Optional.of(new DiscussionDraftCompletion.Recovery(new WorkItemId(ID),"room",List.of("m1"))):Optional.empty();});return service;}
    }
}
