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
import com.yunect.devflow.workitem.api.*;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.yunect.foundation.oidc.FoundationOidcAutoConfiguration;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WorkItemDiscussionAccessSecurityTest {
    private static final String ISSUER="https://identity.example.test";
    private static final UUID ITEM=UUID.fromString("48ce90ea-6206-46a6-b00a-a2c7356a9046");
    private static final RSAKey KEY=key();
    private static RSAKey key(){try{return new RSAKeyGenerator(2048).keyID("key").generate();}catch(Exception e){throw new IllegalStateException(e);}}
    @Test void signedAudienceAndCurrentProjectPermissionsAreEnforced() throws Exception {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(FoundationOidcAutoConfiguration.class))
            .withUserConfiguration(Fixture.class)
            .withPropertyValues("spring.profiles.active=discussion-access-test", "devflow.work-item.api.enabled=true", "yun.oidc.mode=resource-server", "yun.oidc.issuer="+ISSUER,
                "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri="+ISSUER+"/jwks")
            .run(context->{
                assertNull(context.getStartupFailure());
                var grants=context.getBean(InMemoryProjectAccessService.class);var project=new ProjectRef(new TenantId("tenant"),"project");
                var alice=new SubjectRef(ISSUER,"alice",true);var bob=new SubjectRef(ISSUER,"bob",true);
                grants.grant(alice,project,Set.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM));
                grants.grant(bob,project,Set.of(ProjectAction.VIEW));
                var mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
                String path="/api/v1/tenants/tenant/projects/project/work-items/"+ITEM+"/discussion-access";
                mvc.perform(get(path)).andExpect(status().isUnauthorized());
                mvc.perform(get(path).header("Authorization","Bearer "+token("alice","msgflow"))).andExpect(status().isUnauthorized());
                mvc.perform(get(path).header("Authorization","Bearer "+token("alice","devflow"))).andExpect(status().isOk()).andExpect(jsonPath("$.canLink").value(true));
                mvc.perform(get(path).header("Authorization","Bearer "+token("bob","devflow"))).andExpect(status().isOk()).andExpect(jsonPath("$.canLink").value(false));
                grants.revoke(alice,project);
                mvc.perform(get(path).header("Authorization","Bearer "+token("alice","devflow"))).andExpect(status().isForbidden());
                mvc.perform(get(path.replace("tenants/tenant/","tenants/other/")).header("Authorization","Bearer "+token("bob","devflow"))).andExpect(status().isForbidden());
            });
    }
    private static String token(String subject,String audience)throws Exception {
        var now=Instant.now();var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("key").type(new JOSEObjectType("at+jwt")).build(),
            new JWTClaimsSet.Builder().issuer(ISSUER).subject(subject).audience(audience).claim("client_id","desktop").jwtID(UUID.randomUUID().toString()).issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(120))).build());
        jwt.sign(new RSASSASigner(KEY));return jwt.serialize();
    }
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false) @Profile("discussion-access-test") @EnableWebMvc @Import({WorkItemDiscussionAccessController.class,WorkItemExceptionHandler.class}) static class Fixture {
        @Bean TrustedOidcTransport transport() {
            var rest=new RestTemplate();MockRestServiceServer.bindTo(rest).build().expect(manyTimes(),requestTo(ISSUER+"/jwks"))
                .andRespond(withSuccess(new JWKSet(KEY.toPublicJWK()).toString(),MediaType.APPLICATION_JSON));
            var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);return transport;
        }
        @Bean InMemoryProjectAccessService permissions(){return new InMemoryProjectAccessService(new TenantBoundaryGuard());}
        @Bean ProjectContextFactory contexts(){
            TenantRegistryPort tenants=id->Optional.of(new TenantRecord(id,"test",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));
            TenantMembershipPort members=(subject,tenant)->tenant.value().equals("tenant");
            return new ProjectContextFactory(new OidcContextFactory(tenants,members),(subject,project,action)->false);
        }
        @Bean WorkItemQueryService workItems(InMemoryProjectAccessService access){
            var service=mock(WorkItemQueryService.class);
            when(service.get(any(),any(),any())).thenAnswer(call->{
                access.requireAccess(call.getArgument(0),call.getArgument(1),ProjectAction.VIEW);
                if(!((WorkItemId)call.getArgument(2)).value().equals(ITEM))throw new IllegalArgumentException("not found");
                return mock(WorkItemView.class);
            });return service;
        }
    }
}
