package com.yunect.devflow.app;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.*;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
class SecureWorkflowTest {
    private static final String ISSUER = "https://identity.example.test";
    private static final String JWK = ISSUER + "/jwks";
    private static RSAKey key;
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("secure_test").withUsername("secure_test").withPassword("test_password");

    @TestConfiguration(proxyBeanMethods = false)
    @Profile("local-oidc-test")
    static class TestPorts {
        @Bean(destroyMethod = "close") TrustedOidcTransport testOidcTransport() {
            var transport = new TrustedOidcTransport(Map.of(URI.create(ISSUER), List.of()), Map.of(), host -> {
                try { return new java.net.InetAddress[]{java.net.InetAddress.getByAddress(new byte[]{8, 8, 8, 8})}; }
                catch (java.net.UnknownHostException exception) { throw new IllegalStateException(exception); }
            });
            var server = MockRestServiceServer.bindTo(transport.restTemplate()).build();
            server.expect(org.springframework.test.web.client.ExpectedCount.manyTimes(), requestTo(JWK))
                    .andRespond(withSuccess(new JWKSet(key.toPublicJWK()).toString(), MediaType.APPLICATION_JSON));
            return transport;
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean tokenActive = new java.util.concurrent.atomic.AtomicBoolean(true);
    private static final java.util.concurrent.atomic.AtomicBoolean identityAvailable = new java.util.concurrent.atomic.AtomicBoolean(true);
    @TestConfiguration(proxyBeanMethods = false)
    @Profile("live-oidc-test")
    static class LiveTestPorts {
        @Bean(destroyMethod = "close") TrustedOidcTransport liveOidcTransport() {
            var transport = new TrustedOidcTransport(Map.of(URI.create(ISSUER), List.of()), Map.of(), host -> {
                try { return new java.net.InetAddress[]{java.net.InetAddress.getByAddress(new byte[]{8, 8, 8, 8})}; }
                catch (java.net.UnknownHostException exception) { throw new IllegalStateException(exception); }
            });
            var server = MockRestServiceServer.bindTo(transport.restTemplate()).ignoreExpectOrder(true).build();
            server.expect(org.springframework.test.web.client.ExpectedCount.manyTimes(), requestTo(JWK))
                    .andRespond(withSuccess(new JWKSet(key.toPublicJWK()).toString(), MediaType.APPLICATION_JSON));
            server.expect(org.springframework.test.web.client.ExpectedCount.manyTimes(), requestTo(ISSUER + "/introspect"))
                    .andRespond(request -> (identityAvailable.get()
                            ? withSuccess(tokenActive.get() ? "{\"active\":true,\"sub\":\"alice\"}" : "{\"active\":false}", MediaType.APPLICATION_JSON)
                            : org.springframework.test.web.client.response.MockRestResponseCreators.withServerError()).createResponse(request));
            return transport;
        }
    }

    @Test void liveTokenRevocationIsEnforcedByHttpSecurity() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        tokenActive.set(true);
        identityAvailable.set(true);
        var runner = new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, LiveTestPorts.class)
                .withPropertyValues("spring.datasource.url=" + MYSQL.getJdbcUrl(), "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(), "spring.profiles.active=live-oidc-test",
                        "yun.oidc.mode=resource-server", "yun.oidc.issuer=" + ISSUER, "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + JWK,
                        "devflow.identity.live-check.enabled=true", "devflow.identity.introspection-uri=" + ISSUER + "/introspect",
                        "devflow.identity.introspection-client-id=client", "devflow.identity.introspection-client-secret=secret",
                        "devflow.authorization.mode=database", "devflow.work-item.api.enabled=true", "devflow.project.api.enabled=true");
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var tenant = new TenantId("live-token-tenant");
            context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "Test"));
            var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "alice", "ACTIVE");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "VIEW");
            var mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean(IdentityAvailabilityFilter.class))
                    .apply(SecurityMockMvcConfigurers.springSecurity()).build();
            var url = "/api/v1/tenants/live-token-tenant/projects/p/work-items";
            String token = signedToken();
            mvc.perform(get(url).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
            tokenActive.set(false);
            mvc.perform(get(url).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
            tokenActive.set(true);
            identityAvailable.set(false);
            mvc.perform(get(url).header("Authorization", "Bearer " + token)).andExpect(status().isServiceUnavailable());
        });
    }

    @Test void embeddedHttpReturnsServiceUnavailableWhenIdentityIsDown() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        tokenActive.set(true);
        identityAvailable.set(true);
        try (var app = new org.springframework.boot.builder.SpringApplicationBuilder(DevFlowApplication.class, LiveTestPorts.class)
                .properties(Map.ofEntries(
                        Map.entry("server.address", "127.0.0.1"), Map.entry("server.port", "0"),
                        Map.entry("spring.datasource.url", MYSQL.getJdbcUrl()), Map.entry("spring.datasource.username", MYSQL.getUsername()),
                        Map.entry("spring.datasource.password", MYSQL.getPassword()), Map.entry("spring.profiles.active", "live-oidc-test"),
                        Map.entry("yun.oidc.mode", "resource-server"), Map.entry("yun.oidc.issuer", ISSUER),
                        Map.entry("yun.oidc.audience", "devflow"), Map.entry("yun.oidc.jwk-set-uri", JWK),
                        Map.entry("devflow.identity.live-check.enabled", "true"), Map.entry("devflow.identity.introspection-uri", ISSUER + "/introspect"),
                        Map.entry("devflow.identity.introspection-client-id", "client"), Map.entry("devflow.identity.introspection-client-secret", "secret"),
                        Map.entry("devflow.authorization.mode", "database"), Map.entry("devflow.work-item.api.enabled", "true"),
                        Map.entry("devflow.project.api.enabled", "true"))).run()) {
            var tenant = new TenantId("live-http-tenant");
            app.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "Test"));
            var jdbc = new JdbcTemplate(app.getBean(DataSource.class));
            jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "alice", "ACTIVE");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "VIEW");
            int port = ((org.springframework.boot.web.server.context.WebServerApplicationContext) app).getWebServer().getPort();
            var request = java.net.http.HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/tenants/live-http-tenant/projects/p/work-items"))
                    .header("Authorization", "Bearer " + signedToken()).GET().build();
            var client = java.net.http.HttpClient.newHttpClient();
            org.junit.jupiter.api.Assertions.assertEquals(200, client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
            identityAvailable.set(false);
            org.junit.jupiter.api.Assertions.assertEquals(503, client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
            identityAvailable.set(true);
            org.junit.jupiter.api.Assertions.assertEquals(200, client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
            tokenActive.set(false);
            org.junit.jupiter.api.Assertions.assertEquals(401, client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }

    @Test void authenticatedWorkflowEnforcesMembershipAndProjectPermissions() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        var provider = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var sentBody = new java.util.concurrent.atomic.AtomicReference<String>();
        provider.createContext("/chat/completions", exchange -> {
            sentBody.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            byte[] output = "{\"choices\":[{\"message\":{\"content\":\"模拟模型草稿\"}}]}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, output.length);
            exchange.getResponseBody().write(output);
            exchange.close();
        });
        provider.start();
        try {
        var runner = new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
                .withPropertyValues("spring.datasource.url=" + MYSQL.getJdbcUrl(), "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(), "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "spring.profiles.active=local-oidc-test", "yun.oidc.mode=resource-server", "yun.oidc.issuer=" + ISSUER, "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + JWK,
                        "devflow.authorization.mode=database", "devflow.api.enabled=true", "devflow.work-item.api.enabled=true", "devflow.project.api.enabled=true", "devflow.modules.requirement.enabled=true", "devflow.modules.ai-runtime.enabled=true",
                        "devflow.model.enabled=true", "devflow.model.name=local-test", "devflow.model.allow-http=true", "DEVFLOW_MODEL_API_KEY=test-only",
                        "devflow.model.endpoint=http://127.0.0.1:" + provider.getAddress().getPort() + "/chat/completions");
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var tenant = new TenantId("tenant-a");
            context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "研发中心"));
            var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", "tenant-a", ISSUER, "alice", "ACTIVE");
            jdbc.update("INSERT INTO tenant_administrators VALUES (?,?,?,?)", "tenant-a", ISSUER, "alice", true);
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "tenant-a", "p1", ISSUER, "alice", "VIEW");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "tenant-a", "p1", ISSUER, "alice", "EDIT_REQUIREMENT");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "tenant-a", "p1", ISSUER, "alice", "CREATE_WORK_ITEM");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "tenant-a", "p1", ISSUER, "alice", "UPDATE_WORK_ITEM");
            var mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
            var url = "/api/v1/tenants/tenant-a/projects/p1/requirements";
            mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"需求\",\"description\":\"内容\"}"))
                    .andExpect(status().isUnauthorized());
            String token = signedToken();
            String memberChoices = "/api/v1/tenants/tenant-a/projects/p1/members/choices?query=alice";
            mvc.perform(get(memberChoices).header("Authorization", "Bearer " + token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.result.members[0].subject").value("alice"));
            mvc.perform(get(memberChoices).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
            String itemUrl = "/api/v1/tenants/tenant-a/projects/p1/work-items";
            String itemId = UUID.randomUUID().toString();
            String itemBody = "{\"id\":\"" + itemId + "\",\"title\":\"实现验收\"}";
            mvc.perform(post(itemUrl).contentType(MediaType.APPLICATION_JSON).content(itemBody)).andExpect(status().isUnauthorized());
            mvc.perform(post(itemUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(itemBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(itemId));
            mvc.perform(post(itemUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(itemBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(itemId));
            mvc.perform(post(itemUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"" + itemId + "\",\"title\":\"另一项\"}")).andExpect(status().isConflict());
            mvc.perform(get(itemUrl).header("Authorization", "Bearer " + token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.result[0].title").value("实现验收"));
            mvc.perform(patch(itemUrl + "/" + itemId + "/status").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"expectedVersion\":1,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
            mvc.perform(patch(itemUrl + "/" + itemId + "/status").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"expectedVersion\":1,\"status\":\"DONE\"}")).andExpect(status().isConflict());
            mvc.perform(get(itemUrl + "/" + itemId + "/history").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].to").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.result[0].actorSubject").value("alice"));
            mvc.perform(post(url).header("Authorization", "Bearer " + signedToken("alice ")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"需求\",\"description\":\"内容\"}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/tenants/tenant-a/projects/p1%20/requirements").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"需求\",\"description\":\"内容\"}")).andExpect(status().is4xxClientError());
            String requestId = UUID.randomUUID().toString();
            String requirementBody = "{\"id\":\"" + requestId + "\",\"title\":\"需求\",\"description\":\"内容\"}";
            var response = mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content(requirementBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1)).andReturn().getResponse().getContentAsString();
            assertThat(response).contains("需求");
            String requirementId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).path("result").path("id").asText();
            assertThat(requirementId).isEqualTo(requestId);
            var requirements = context.getBean(com.yunect.devflow.requirement.internal.JdbcRequirementStore.class);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> requirements.get(
                    new com.yunect.devflow.project.api.ProjectRef(tenant, "p1 "), UUID.fromString(requirementId), 1));
            mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(requirementBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(requestId));
            mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + requestId + "\",\"title\":\"不同\",\"description\":\"内容\"}"))
                    .andExpect(status().isConflict());
            String runUrl = "/api/v1/tenants/tenant-a/projects/p1/ai-runs";
            String runRequestId = UUID.randomUUID().toString();
            String runBody = "{\"id\":\"" + runRequestId + "\",\"requirementId\":\"" + requirementId + "\",\"version\":1,\"skillId\":\"requirements-check\"}";
            var runResponse = mvc.perform(post(runUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content(runBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("PENDING")).andReturn().getResponse().getContentAsString();
            String runId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(runResponse).path("result").path("id").asText();
            assertThat(runId).isEqualTo(runRequestId);
            mvc.perform(get(runUrl).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].id").value(runId));
            mvc.perform(post(runUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(runBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(runId));
            String stuckId = UUID.randomUUID().toString();
            mvc.perform(post(runUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                            .content(runBody.replace(runRequestId, stuckId))).andExpect(status().isOk());
            jdbc.update("UPDATE ai_runs SET status='RUNNING', started_at=UTC_TIMESTAMP(6) - INTERVAL 661 SECOND WHERE id=?", stuckId);
            jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", "tenant-a", ISSUER, "bob", "ACTIVE");
            jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", "tenant-a", "p1", ISSUER, "bob", "VIEW");
            String projectUrl = "/api/v1/tenants/tenant-a/projects";
            String projectBody = "{\"projectId\":\"delivery-1\",\"name\":\"交付项目\"}";
            mvc.perform(post(projectUrl).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(projectBody)).andExpect(status().isForbidden());
            mvc.perform(post(projectUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(projectBody))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.name").value("交付项目"));
            mvc.perform(post(projectUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"projectId\":\"delivery-2\",\"name\":\"第二个项目\"}")).andExpect(status().isOk());
            mvc.perform(get(projectUrl + "/page")).andExpect(status().isUnauthorized());
            mvc.perform(get(projectUrl + "/page").header("Authorization", "Bearer " + signedToken("bob")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
            mvc.perform(get(projectUrl + "/page").param("limit", "1").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1))
                    .andExpect(jsonPath("$.result.nextCursor").value("delivery-1"));
            mvc.perform(get(projectUrl + "/page").param("after", "delivery-1").param("limit", "1").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].project.localId").value("delivery-2"));
            var home = new TenantId("guest-home");
            context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(home, "协作中心"));
            jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", home.value(), ISSUER, "carol", "ACTIVE");
            String guestToken = signedToken("carol");
            String invitedProject = projectUrl + "/delivery-1";
            String invitationId = UUID.randomUUID().toString();
            String invitations = invitedProject + "/invitations";
            String invitationBody = "{\"id\":\"" + invitationId + "\",\"issuer\":\"" + ISSUER + "\",\"subject\":\"carol\",\"homeTenant\":\"guest-home\",\"permissions\":[\"VIEW\",\"CREATE_WORK_ITEM\",\"EDIT_REQUIREMENT\"],\"expiresAt\":\"" + Instant.now().plusSeconds(3600) + "\"}";
            mvc.perform(post(invitations).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(invitationBody)).andExpect(status().isOk());
            mvc.perform(get(invitations+"/managed-page").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(invitationId));
            mvc.perform(get(invitations+"/managed-page").header("Authorization","Bearer "+guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitations+"/managed-page").param("beforeId",invitationId).header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
            mvc.perform(get(invitedProject + "/work-items").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/tenants/guest-home/invitations").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].status").value("PENDING"));
            mvc.perform(get("/api/v1/tenants/guest-home/invitations/page")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/v1/tenants/guest-home/invitations/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/tenants/guest-home/invitations/page").param("limit", "1").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].status").value("PENDING"));
            String accept = "/api/v1/tenants/guest-home/invitations/tenant-a/delivery-1/" + invitationId + "/accept";
            mvc.perform(post(accept).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
            mvc.perform(post(accept).header("Authorization", "Bearer " + guestToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("ACCEPTED"));
            mvc.perform(get(invitedProject + "/summary").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.name").value("交付项目"));
            mvc.perform(get(invitedProject + "/my-permissions").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result", org.hamcrest.Matchers.hasItem("VIEW")))
                    .andExpect(jsonPath("$.result", org.hamcrest.Matchers.hasItem("CREATE_WORK_ITEM")))
                    .andExpect(jsonPath("$.result", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("UPDATE_WORK_ITEM"))));
            mvc.perform(get(projectUrl).header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(itemUrl).header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            String guestItem = UUID.randomUUID().toString();
            mvc.perform(post(invitedProject + "/work-items").header("Authorization", "Bearer " + guestToken).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"" + guestItem + "\",\"title\":\"跨中心协作\"}")).andExpect(status().isOk());
            String rootProject=projectUrl+"/delivery-2",rootInvitation=UUID.randomUUID().toString();
            mvc.perform(put(invitedProject+"/hierarchy").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"parentId\":\"delivery-2\",\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isOk());
            var scopedSearch=get("/api/v1/my/search").param("tenant","tenant-a").param("project","delivery-2").param("kind","WORK_ITEM").param("keyword","跨中心").param("descendants","true").header("Authorization","Bearer "+guestToken);
            mvc.perform(scopedSearch).andExpect(status().isForbidden());
            String rootInviteBody="{\"id\":\""+rootInvitation+"\",\"issuer\":\""+ISSUER+"\",\"subject\":\"carol\",\"homeTenant\":\"guest-home\",\"permissions\":[\"VIEW\"],\"expiresAt\":\""+Instant.now().plusSeconds(3600)+"\"}";
            mvc.perform(post(rootProject+"/invitations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(rootInviteBody)).andExpect(status().isOk());
            mvc.perform(post("/api/v1/tenants/guest-home/invitations/tenant-a/delivery-2/"+rootInvitation+"/accept").header("Authorization","Bearer "+guestToken)).andExpect(status().isOk());
            mvc.perform(scopedSearch).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(guestItem)));
            mvc.perform(get("/api/v1/my/search/projects/scope").param("tenant","tenant-a").param("project","delivery-2").header("Authorization","Bearer "+guestToken)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("delivery-1")));
            String assignment = invitedProject + "/work-items/" + guestItem + "/assignee";
            String assignCarol = "{\"expectedVersion\":1,\"issuer\":\"" + ISSUER + "\",\"subject\":\"carol\"}";
            mvc.perform(put(assignment).header("Authorization", "Bearer " + guestToken).contentType(MediaType.APPLICATION_JSON).content(assignCarol)).andExpect(status().isForbidden());
            mvc.perform(put(assignment).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(assignCarol))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("carol"));
            mvc.perform(patch(invitedProject + "/work-items/" + guestItem + "/status").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"status\":\"BLOCKED\",\"reason\":\"等待外部接口\"}")).andExpect(status().isOk());
            mvc.perform(get(invitedProject + "/work-items/mine").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(guestItem));
            mvc.perform(get(invitedProject + "/work-items/mine/unfinished")).andExpect(status().isUnauthorized());
            mvc.perform(get(invitedProject + "/work-items/mine/unfinished").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(guestItem));
            mvc.perform(get(invitedProject + "/work-items/mine/unfinished/planned").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(guestItem)).andExpect(jsonPath("$.result.items[0].priority").value("NORMAL"));
            mvc.perform(get(invitedProject + "/work-items/mine/planned").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(guestItem));
            mvc.perform(get("/api/v1/my/work-items")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(guestItem))
                    .andExpect(jsonPath("$.result.items[0].project.name").value("交付项目"))
                    .andExpect(jsonPath("$.result.items[0].priority").value("NORMAL"))
                    .andExpect(jsonPath("$.result.items[0].blockReason").value("等待外部接口"));
            mvc.perform(get(invitedProject + "/work-items/" + guestItem + "/assignment-history").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].newSubject").value("carol"));
            mvc.perform(post(invitedProject + "/requirements").header("Authorization", "Bearer " + guestToken).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"" + UUID.randomUUID() + "\",\"title\":\"协作需求\",\"description\":\"内容\"}")).andExpect(status().isOk());
            mvc.perform(get(invitedProject + "/permission-history").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", home.value());
            mvc.perform(get(invitedProject + "/work-items").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            jdbc.update("UPDATE tenant_memberships SET status='ACTIVE' WHERE tenant_id=?", home.value());
            mvc.perform(get(invitedProject + "/work-items").header("Authorization", "Bearer " + guestToken)).andExpect(status().isOk());
            mvc.perform(post(invitations + "/" + invitationId + "/revoke").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
            mvc.perform(scopedSearch).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(guestItem))));
            mvc.perform(get("/api/v1/my/search/projects/scope").param("tenant","tenant-a").param("project","delivery-2").header("Authorization","Bearer "+guestToken)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("delivery-1"))));
            mvc.perform(post(rootProject+"/invitations/"+rootInvitation+"/revoke").header("Authorization","Bearer "+token)).andExpect(status().isOk());
            mvc.perform(get("/api/v1/my/work-items").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0)).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("等待外部接口"))));
            mvc.perform(get(invitedProject + "/summary").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitedProject + "/work-items/mine").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitedProject + "/work-items/mine/unfinished").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitedProject + "/work-items/mine/unfinished/planned").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitedProject + "/work-items/mine/planned").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get(invitedProject + "/my-permissions").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/tenants/guest-home/invitations/page").header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
            mvc.perform(get(invitedProject + "/work-items").header("Authorization", "Bearer " + guestToken)).andExpect(status().isForbidden());
            mvc.perform(put(assignment).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content(assignCarol.replace("\"expectedVersion\":1", "\"expectedVersion\":2"))).andExpect(status().isBadRequest());
            mvc.perform(get(invitations + "/" + invitationId + "/history").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(3));
            mvc.perform(post(projectUrl + "/delivery-1/work-items").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"" + UUID.randomUUID() + "\",\"title\":\"新项目事项\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("新项目事项"));
            String grantsUrl = projectUrl + "/delivery-1/members/permissions";
            String grant = "{\"issuer\":\"" + ISSUER + "\",\"subject\":\"bob\",\"permissions\":[\"VIEW\"],\"expectedRevision\":0}";
            mvc.perform(put(grantsUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(grant)).andExpect(status().isOk());
            mvc.perform(put(grantsUrl).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(grant)).andExpect(status().isConflict());
            String queryMember = "{\"issuer\":\"" + ISSUER + "\",\"subject\":\"bob\"}";
            mvc.perform(post(grantsUrl + "/query").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(queryMember))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
            mvc.perform(post(grantsUrl + "/query").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(queryMember))
                    .andExpect(status().isForbidden());
            mvc.perform(get(projectUrl).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.result[0].name").value("交付项目"));
            mvc.perform(get(projectUrl + "/delivery-1/permission-history").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].targetSubject").value("bob"));
            mvc.perform(patch(itemUrl + "/" + itemId + "/status").header("Authorization", "Bearer " + signedToken("bob"))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"status\":\"DONE\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post(runUrl + "/" + stuckId + "/recover").header("Authorization", "Bearer " + signedToken("bob")))
                    .andExpect(status().isForbidden());
            mvc.perform(post(runUrl + "/" + stuckId + "/recover").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.recovered").value(true)).andExpect(jsonPath("$.result.run.status").value("FAILED"));
            mvc.perform(post(runUrl + "/" + runId + "/execute").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("SUCCEEDED"));
            assertThat(sentBody.get()).contains("需求", "内容", "local-test");
            mvc.perform(get(runUrl + "/" + runId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.draft").value("模拟模型草稿"));
            mvc.perform(post(runUrl + "/" + runId + "/reviews").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":0,\"content\":\"人工修订\",\"decision\":\"DRAFT\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
            mvc.perform(post(runUrl + "/" + runId + "/reviews").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"content\":\"人工确认\",\"decision\":\"CONFIRMED\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(2));
            mvc.perform(post(runUrl + "/" + runId + "/reviews").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"content\":\"旧数据\",\"decision\":\"DRAFT\"}"))
                    .andExpect(status().isConflict());
            mvc.perform(post(runUrl + "/" + runId + "/reviews").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":2,\"content\":\"确认后修改\",\"decision\":\"DRAFT\"}"))
                    .andExpect(status().isConflict());
            jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", "tenant-a");
            mvc.perform(get(itemUrl).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
            mvc.perform(get(runUrl).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
            mvc.perform(get(runUrl + "/" + runId).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
            mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"需求\",\"description\":\"内容\"}")).andExpect(status().isForbidden());
        });
        } finally { provider.stop(0); }
    }

    private static String signedToken() throws Exception {
        return signedToken("alice");
    }

    @Test void workItemsRemainAvailableWhenRequirementsAndAiAreDisabled() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
                .withPropertyValues("spring.datasource.url=" + MYSQL.getJdbcUrl(), "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(), "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "spring.profiles.active=local-oidc-test", "yun.oidc.mode=resource-server", "yun.oidc.issuer=" + ISSUER,
                        "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + JWK, "devflow.authorization.mode=database", "devflow.work-item.api.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("work-item-api")
                            .doesNotContain("personal-portfolio", "requirement-api", "requirement-work-item-link", "ai-workflow", "design-artifact-api");
                    var tenant = new TenantId("work-without-requirement");
                    context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "独立测试"));
                    var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "alice", "ACTIVE");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "VIEW");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "CREATE_WORK_ITEM");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "UPDATE_WORK_ITEM");
                    var mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
                    mvc.perform(get("/api/v1/tenants/work-without-requirement/projects/p/design-artifacts").param("requirementId",UUID.randomUUID().toString()).header("Authorization", "Bearer " + signedToken())).andExpect(status().isNotFound());
                    String path = "/api/v1/tenants/work-without-requirement/projects/p/work-items";
                    String id = UUID.randomUUID().toString();
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + id + "\",\"title\":\"独立工作项\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.type").value("TASK"));
                    String defectId = UUID.randomUUID().toString();
                    String defect = "{\"id\":\"" + defectId + "\",\"title\":\"保存失败\",\"type\":\"DEFECT\"}";
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(defect))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.type").value("DEFECT"));
                    mvc.perform(get(path + "/page?type=DEFECT&limit=1").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].type").value("DEFECT"));
                    mvc.perform(get(path + "/page?type=DEFECT&status=TODO&keyword=保存").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(1));
                    mvc.perform(get(path + "/page?assigneeSubject=alex").header("Authorization", "Bearer " + signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(get(path + "/page?limit=101").header("Authorization", "Bearer " + signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(get(path + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String blockedId = UUID.randomUUID().toString();
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + blockedId + "\",\"title\":\"等待依赖\"}")).andExpect(status().isOk());
                    String blockPath = path + "/" + blockedId + "/status";
                    mvc.perform(patch(blockPath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"status\":\"BLOCKED\"}")).andExpect(status().isBadRequest());
                    mvc.perform(patch(blockPath).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"status\":\"BLOCKED\",\"reason\":\"等待接口\"}")).andExpect(status().isForbidden());
                    mvc.perform(patch(blockPath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"status\":\"BLOCKED\",\"reason\":\"等待接口\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("BLOCKED"));
                    mvc.perform(get(path + "/" + blockedId + "/history").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("等待接口"));
                    String resumeRequest=UUID.randomUUID().toString(),resumeBody="{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\",\"reason\":\"接口已开放并验证\",\"requestId\":\""+resumeRequest+"\"}";
                    mvc.perform(patch(blockPath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(resumeBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
                    mvc.perform(patch(blockPath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(resumeBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(get(path + "/" + blockedId + "/history").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[1].reason").value("接口已开放并验证"));
                    mvc.perform(get(path + "/" + defectId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk());
                    mvc.perform(get(path + "/" + defectId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(defect.replace("DEFECT", "TASK")))
                            .andExpect(status().isConflict());
                    String details = path + "/" + defectId + "/details";
                    String detailBody = "{\"expectedVersion\":1,\"description\":\"缺陷说明\",\"reproduction\":\"点击保存\",\"expected\":\"保存成功\",\"actual\":\"页面无响应\"}";
                    mvc.perform(put(details).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(detailBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(get(details).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.details.reproduction").value("点击保存"));
                    mvc.perform(get(details + "/history").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.length()").value(1));
                    mvc.perform(get(details).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String plan = path + "/" + defectId + "/plan";
                    String comments = path + "/" + defectId + "/comments";
                    String comment = "{\"id\":\"" + UUID.randomUUID() + "\",\"body\":\"请核对保存问题\"}";
                    mvc.perform(post(comments).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(comment))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.body").value("请核对保存问题"));
                    mvc.perform(get(comments).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.length()").value(1));
                    mvc.perform(get(comments).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(comments + "/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(1));
                    mvc.perform(get(comments + "/page?limit=101").header("Authorization", "Bearer " + signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(get(comments + "/page?before=" + UUID.randomUUID()).header("Authorization", "Bearer " + signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(get(comments + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(put(plan).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":2,\"title\":\"保存失败待修复\",\"priority\":\"HIGH\",\"startDate\":\"2026-11-20\",\"dueDate\":\"2026-11-25\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(get(plan).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.plan.priority").value("HIGH")).andExpect(jsonPath("$.result.plan.dueDate").value("2026-11-25"));
                    mvc.perform(get(plan + "/history").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.length()").value(1));
                    mvc.perform(put(plan).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":3,\"title\":\"日期校验\",\"priority\":\"NORMAL\",\"startDate\":\"0999-12-31\"}"))
                            .andExpect(status().isBadRequest());
                    String childParent = UUID.randomUUID().toString(), plannedChild=UUID.randomUUID().toString(), plannedRequest=UUID.randomUUID().toString();
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+childParent+"\",\"title\":\"父任务\"}")).andExpect(status().isOk());
                    String childUrl=path+"/"+childParent+"/children", childBody="{\"requestId\":\""+plannedRequest+"\",\"childId\":\""+plannedChild+"\",\"expectedParentRevision\":1,\"title\":\"分派的子任务\",\"type\":\"TASK\",\"planning\":{\"assigneeIssuer\":\""+ISSUER+"\",\"assigneeSubject\":\"alice\",\"startDate\":\"2026-11-22\",\"dueDate\":\"2026-11-25\",\"priority\":\"URGENT\"}}";
                    mvc.perform(post(childUrl).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(childBody)).andExpect(status().isForbidden());
                    String unavailableChild=childBody.replace(plannedChild,UUID.randomUUID().toString()).replace(plannedRequest,UUID.randomUUID().toString()).replace("alice","not-a-member");
                    mvc.perform(post(childUrl).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(unavailableChild)).andExpect(status().isBadRequest());
                    mvc.perform(post(childUrl).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(childBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("alice"));
                    mvc.perform(post(childUrl).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(childBody)).andExpect(status().isOk());
                    mvc.perform(post(childUrl).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(childBody.replace("2026-11-25","2026-11-26"))).andExpect(status().isConflict());
                    mvc.perform(get(childUrl+"/requests/"+plannedRequest).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(childUrl+"/requests/"+plannedRequest).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.confirmed").value(true)).andExpect(jsonPath("$.result.childId").value(plannedChild));
                    mvc.perform(get(childUrl+"/requests/"+UUID.randomUUID()).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.confirmed").value(false));

                    mvc.perform(get(path+"/"+plannedChild+"/plan").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value("2026-11-25")).andExpect(jsonPath("$.result.plan.priority").value("URGENT"));
                    mvc.perform(get(path + "/" + id + "/requirement-link").header("Authorization", "Bearer " + signedToken())).andExpect(status().isNotFound());
                });
    }

    @Test void workItemAttachmentsStartWithoutRequirementModule(@org.junit.jupiter.api.io.TempDir java.nio.file.Path attachmentRoot) throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
                .withPropertyValues("spring.datasource.url=" + MYSQL.getJdbcUrl(), "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(), "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "spring.profiles.active=local-oidc-test", "yun.oidc.mode=resource-server", "yun.oidc.issuer=" + ISSUER,
                        "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + JWK, "devflow.authorization.mode=database",
                        "devflow.work-item.api.enabled=true", "devflow.project.api.enabled=true", "devflow.requirement.api.enabled=false",
                        "devflow.modules.requirement.enabled=false", "devflow.modules.attachments.enabled=true", "devflow.attachments.local-root=" + attachmentRoot)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(WorkItemAttachmentController.class).doesNotHaveBean(RequirementAttachmentController.class);
                    assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("work-item-attachments").doesNotContain("requirement-attachments");
                });
    }

    @Test void approvalApiRequiresReviewerPermissionAndPreventsSelfApproval() throws Exception {
        key=new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class,TestPorts.class)
          .withPropertyValues("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver","spring.profiles.active=local-oidc-test","yun.oidc.mode=resource-server","yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWK,"devflow.authorization.mode=database","devflow.work-item.api.enabled=true","devflow.project.api.enabled=true","devflow.modules.time.enabled=true")
          .run(context->{assertThat(context).hasNotFailed();var tenant=new TenantId("approval-api");context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant,"工时审批"));var jdbc=new JdbcTemplate(context.getBean(DataSource.class));for(String subject:List.of("alice","bob","carol"))jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),ISSUER,subject,"ACTIVE");for(String permission:List.of("VIEW","VIEW_PROJECT_TIME","MANAGE_PROJECT_TIME"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice",permission);for(String permission:List.of("VIEW","LOG_TIME","CREATE_WORK_ITEM"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob",permission);jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"carol","VIEW");jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"p","项目",ISSUER,"alice");
           var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();String root="/api/v1/tenants/approval-api/projects/p",item=UUID.randomUUID().toString(),entry=UUID.randomUUID().toString();mvc.perform(post(root+"/work-items").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+item+"\",\"title\":\"任务\"}")).andExpect(status().isOk());mvc.perform(post(root+"/time-entries").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+entry+"\",\"workItemId\":\""+item+"\",\"workDate\":\"2026-11-19\",\"hours\":1,\"activity\":\"研发\",\"description\":\"\"}")).andExpect(status().isOk());mvc.perform(get(root+"/work-items/export.csv")).andExpect(status().isUnauthorized());mvc.perform(get(root+"/work-items/export.csv").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("任务")));mvc.perform(get(root+"/work-items/export.csv").header("Authorization","Bearer "+signedToken("nobody"))).andExpect(status().isForbidden());String path=root+"/time-entries/"+entry+"/approval",submit="{\"entryVersion\":1,\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"SUBMIT\"}",review="{\"ownerIssuer\":\""+ISSUER+"\",\"ownerSubject\":\"bob\",\"entryVersion\":1,\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"action\":\"APPROVE\"}";
           mvc.perform(post(path).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(submit)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("SUBMITTED"));mvc.perform(get("/api/v1/my/time-approval-projects").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));mvc.perform(get("/api/v1/my/time-approval-projects").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].project.localId").value("p"));mvc.perform(get("/api/v1/my/time-approval-projects/queue").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.groups.length()").value(0));mvc.perform(get("/api/v1/my/time-approval-projects/queue").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.groups[0].items[0].actorSubject").value("bob"));mvc.perform(get(root+"/time-approval-queue").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(root+"/time-approval-queue").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].actorSubject").value("bob"));mvc.perform(post(path).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isForbidden());mvc.perform(get(path).param("ownerIssuer",ISSUER).param("ownerSubject","bob").header("Authorization","Bearer "+signedToken("carol"))).andExpect(status().isForbidden());mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("APPROVED"));mvc.perform(get(root+"/time-approval-queue").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));mvc.perform(post(root+"/time-entries/"+entry+"/void").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"reason\":\"重复\"}")).andExpect(status().isConflict());mvc.perform(get(path+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));mvc.perform(get(path+"/history").param("limit","1").param("before","2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].revision").value(1));mvc.perform(get(path+"/history").param("ownerIssuer",ISSUER).param("ownerSubject","bob").param("before","2").header("Authorization","Bearer "+signedToken("carol"))).andExpect(status().isForbidden());mvc.perform(get(path+"/history").param("before","0").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
          });
    }

    @Test void periodLockApiProtectsTimeWritesWithRealPermissions() throws Exception {
        key=new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class,TestPorts.class)
          .withPropertyValues("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver","spring.profiles.active=local-oidc-test","yun.oidc.mode=resource-server","yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWK,"devflow.authorization.mode=database","devflow.work-item.api.enabled=true","devflow.project.api.enabled=true","devflow.modules.time.enabled=true")
          .run(context->{assertThat(context).hasNotFailed();assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("project-time-period-lock");var tenant=new TenantId("period-api");context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant,"周期锁定"));var jdbc=new JdbcTemplate(context.getBean(DataSource.class));for(String subject:List.of("alice","bob"))jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),ISSUER,subject,"ACTIVE");for(String permission:List.of("VIEW","VIEW_PROJECT_TIME","MANAGE_PROJECT_TIME","LOG_TIME","CREATE_WORK_ITEM"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice",permission);for(String permission:List.of("VIEW","LOG_TIME"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob",permission);jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"p","项目",ISSUER,"alice");
           var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();String root="/api/v1/tenants/period-api/projects/p",lock=root+"/time-period-lock",id=UUID.randomUUID().toString(),body="{\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\",\"lockedThrough\":\"2026-11-19\",\"reason\":\"结算\"}";
           mvc.perform(post(root+"/work-items").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+id+"\",\"title\":\"任务\"}")).andExpect(status().isOk());mvc.perform(put(lock).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());mvc.perform(put(lock).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());mvc.perform(get(lock).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.lockedThrough").value("2026-11-19"));mvc.perform(get(lock+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
           mvc.perform(post(root+"/time-entries").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+UUID.randomUUID()+"\",\"workItemId\":\""+id+"\",\"workDate\":\"2026-11-19\",\"hours\":1,\"activity\":\"研发\",\"description\":\"\"}")).andExpect(status().isLocked());
          });
    }

    @Test void workflowApiEnforcesProjectPermissionsAndAppliesRules() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
          .withPropertyValues("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver","spring.profiles.active=local-oidc-test","yun.oidc.mode=resource-server","yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWK,"devflow.authorization.mode=database","devflow.work-item.api.enabled=true","devflow.project.api.enabled=true")
          .run(context->{assertThat(context).hasNotFailed();assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("work-item-workflow-configuration");var tenant=new TenantId("workflow-api");context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant,"工作流"));var jdbc=new JdbcTemplate(context.getBean(DataSource.class));
           for(String subject:List.of("alice","bob"))jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),ISSUER,subject,"ACTIVE");
           for(String permission:List.of("VIEW","MANAGE_PROJECT","CREATE_WORK_ITEM","UPDATE_WORK_ITEM"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice",permission);
           jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"p","项目",ISSUER,"alice");
           var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();String path="/api/v1/tenants/workflow-api/projects/p/work-item-workflows/TASK";String request=UUID.randomUUID().toString();String body="{\"requestId\":\""+request+"\",\"expectedRevision\":0,\"edges\":[{\"from\":\"TODO\",\"to\":\"BLOCKED\"},{\"from\":\"IN_PROGRESS\",\"to\":\"DONE\"},{\"from\":\"IN_PROGRESS\",\"to\":\"BLOCKED\"},{\"from\":\"BLOCKED\",\"to\":\"IN_PROGRESS\"},{\"from\":\"DONE\",\"to\":\"IN_PROGRESS\"}]}";
           mvc.perform(get(path)).andExpect(status().isUnauthorized());mvc.perform(get(path).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(0));
           mvc.perform(put(path).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());mvc.perform(put(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value(1));mvc.perform(put(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
           mvc.perform(get(path+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(path+"/history").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(1));
           mvc.perform(get(path+"/history/page").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(path+"/history/page").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].revision").value(1));mvc.perform(get(path+"/history/page").param("before","0").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());
           String item=UUID.randomUUID().toString(),items="/api/v1/tenants/workflow-api/projects/p/work-items";mvc.perform(post(items).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+item+"\",\"title\":\"任务\"}")).andExpect(status().isOk());mvc.perform(patch(items+"/"+item+"/status").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isBadRequest());
           jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=?",tenant.value(),"p",ISSUER,"bob");mvc.perform(get(path).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
          });
    }

    @Test void gitLabRequirementIntegrationStartsWithoutWorkItemModule() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
            .withPropertyValues("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver","spring.profiles.active=local-oidc-test","yun.oidc.mode=resource-server","yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWK,"devflow.authorization.mode=database","devflow.modules.work-item.enabled=false","devflow.work-item.api.enabled=false","devflow.project.api.enabled=true","devflow.requirement.api.enabled=true","devflow.modules.requirement.enabled=true","devflow.modules.code-reference.enabled=true","devflow.gitlab.webhook.enabled=true","devflow.gitlab.auto-link.enabled=true","devflow.gitlab.auto-link.issuer="+ISSUER,"devflow.gitlab.auto-link.subject=bot","devflow.gitlab.backfill.enabled=true","devflow.gitlab.backfill.base-url=https://git.example","devflow.gitlab.backfill.token=test-token")
            .run(context->{assertThat(context).hasNotFailed();assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("business-code-api","project-gitlab-webhook","gitlab-auto-link-configured","gitlab-push-backfill").doesNotContain("code-reference-api","project-gitlab-event-link");assertThat(context).hasSingleBean(GitLabBindingController.class);assertThat(context).hasSingleBean(GitLabAutoLinkSchedulerConfiguration.class);assertThat(context).hasSingleBean(com.yunect.devflow.code.internal.GitLabBackfillService.class);});
    }

    @Test void dependencyApiEnforcesProjectPermissionsAndRejectsCycles() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
          .withPropertyValues("spring.datasource.url="+MYSQL.getJdbcUrl(),"spring.datasource.username="+MYSQL.getUsername(),"spring.datasource.password="+MYSQL.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver","spring.profiles.active=local-oidc-test","yun.oidc.mode=resource-server","yun.oidc.issuer="+ISSUER,"yun.oidc.audience=devflow","yun.oidc.jwk-set-uri="+JWK,"devflow.authorization.mode=database","devflow.work-item.api.enabled=true","devflow.project.api.enabled=true")
          .run(context->{assertThat(context).hasNotFailed();assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("work-item-dependencies");var tenant=new TenantId("dependency-api");context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant,"依赖测试"));var jdbc=new JdbcTemplate(context.getBean(DataSource.class));jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),ISSUER,"alice","ACTIVE");jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),ISSUER,"bob","ACTIVE");for(var permission:List.of("VIEW","CREATE_WORK_ITEM","UPDATE_WORK_ITEM"))jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice",permission);jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"p","项目",ISSUER,"alice");var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();String path="/api/v1/tenants/dependency-api/projects/p/work-items",a=UUID.randomUUID().toString(),b=UUID.randomUUID().toString();
           mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+a+"\",\"title\":\"后置任务\"}")).andExpect(status().isOk());mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+b+"\",\"title\":\"前置任务\"}")).andExpect(status().isOk());
           mvc.perform(get(path+"/summary/planned-date").param("asOf","2026-11-22").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.asOf").value("2026-11-22")).andExpect(jsonPath("$.result.items[0].unscheduled").value(2));mvc.perform(get(path+"/summary/planned-date").param("asOf","2026-11-22")).andExpect(status().isUnauthorized());mvc.perform(get(path+"/summary/planned-date").param("asOf","invalid").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());
           mvc.perform(get(path+"/summary/planned-date/items").param("asOf","2026-11-22").param("type","TASK").param("category","unscheduled").param("limit","1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.nextCursor").isNotEmpty());
           mvc.perform(get(path+"/summary/planned-date/items/planned").param("asOf","2026-11-22").param("type","TASK").param("category","unscheduled").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.title").isNotEmpty()).andExpect(jsonPath("$.result.items[0].dueDate").doesNotExist());
           String dep=path+"/"+a+"/dependencies",request=UUID.randomUUID().toString(),body="{\"requestId\":\""+request+"\",\"prerequisiteId\":\""+b+"\",\"add\":true}";
           mvc.perform(post(dep).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());mvc.perform(post(dep).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());mvc.perform(post(dep).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());mvc.perform(get(dep).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(b));String reverse="{\"requestId\":\""+UUID.randomUUID()+"\",\"prerequisiteId\":\""+a+"\",\"add\":true}";mvc.perform(post(path+"/"+b+"/dependencies").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(reverse)).andExpect(status().isConflict());
           mvc.perform(put(path+"/"+a+"/assignee").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\""+ISSUER+"\",\"subject\":\"alice\"}")).andExpect(status().isOk());mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].dependency.total").value(1)).andExpect(jsonPath("$.result.items[0].dependency.unfinished").value(1)).andExpect(jsonPath("$.result.items[0].dependency.unknown").value(0));
           mvc.perform(get(path+"/"+b+"/dependencies/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].itemId").value(a)).andExpect(jsonPath("$.result.items[0].prerequisiteId").value(b)).andExpect(jsonPath("$.result.items[0].added").value(true));mvc.perform(get(dep+"/history").param("beforeAt","2099-01-01T00:00:00.123456").param("beforeRequest",UUID.randomUUID().toString()).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));mvc.perform(get(dep+"/history").param("beforeAt","2026-11-22T00:00:00").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");mvc.perform(get(dep+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(path+"/summary/planned-date").param("asOf","2026-11-22").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(path+"/summary/planned-date/items").param("asOf","2026-11-22").param("type","TASK").param("category","unscheduled").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());mvc.perform(get(path+"/summary/planned-date/items/planned").param("asOf","2026-11-22").param("type","TASK").param("category","unscheduled").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
          });
    }

    @Test void workItemsRunWithoutAiModuleOrModel(@org.junit.jupiter.api.io.TempDir java.nio.file.Path attachmentRoot) throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class, TestPorts.class)
                .withPropertyValues("spring.datasource.url=" + MYSQL.getJdbcUrl(), "spring.datasource.username=" + MYSQL.getUsername(),
                        "spring.datasource.password=" + MYSQL.getPassword(), "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                        "spring.profiles.active=local-oidc-test", "yun.oidc.mode=resource-server", "yun.oidc.issuer=" + ISSUER,
                        "yun.oidc.audience=devflow", "yun.oidc.jwk-set-uri=" + JWK, "devflow.authorization.mode=database",
                        "devflow.work-item.api.enabled=true", "devflow.project.api.enabled=true", "devflow.requirement.api.enabled=true", "devflow.modules.requirement.enabled=true", "devflow.modules.personal-workbench.enabled=true", "devflow.modules.time.enabled=true", "devflow.modules.test-management.enabled=true", "devflow.modules.design-artifact.enabled=true", "devflow.modules.code-reference.enabled=true", "devflow.modules.attachments.enabled=true", "devflow.attachments.local-root="+attachmentRoot.toString())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AssemblyStatus.class).capabilities()).contains("work-item-api", "work-item-status-summary-v2", "work-item-unknown-status-repair", "requirement-api", "requirement-unknown-filter", "personal-portfolio", "test-management-api", "test-execution-summary", "test-execution-project-page", "test-execution-date-filter", "design-artifact-api", "manual-task-initial-planning", "manual-task-initial-priority", "standalone-work-item-initial-plan", "standalone-work-item-initial-priority", "manual-task-source-bound", "work-item-acknowledgement", "work-item-acknowledgement-history", "personal-portfolio-acknowledgement", "work-item-acknowledgement-auto-due", "personal-saved-views-acknowledgement").doesNotContain("ai-workflow");
                    var tenant = new TenantId("work-only");
                    context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(tenant, "测试中心"));
                    var jdbc = new JdbcTemplate(context.getBean(DataSource.class));
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "alice", "ACTIVE");
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", tenant.value(), ISSUER, "bob", "ACTIVE");
                    var secondTenant = new TenantId("zz-private");
                    context.getBean(TenantRegistryAdminPort.class).register(new RegisterTenantCommand(secondTenant, "仅爱丽丝所属"));
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", secondTenant.value(), ISSUER, "alice", "ACTIVE");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "VIEW");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "CREATE_WORK_ITEM");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "UPDATE_WORK_ITEM");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "EDIT_REQUIREMENT");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "VIEW");
                    jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))", tenant.value(), "p", "测试项目", ISSUER, "alice");
                    var mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
                    mvc.perform(delete("/api/v1/tenants/work-only/projects/p/requirements/" + UUID.randomUUID())
                            .header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isMethodNotAllowed()).andExpect(header().string("Allow", org.hamcrest.Matchers.containsString("PUT")))
                            .andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
                    String recentPath="/api/v1/my/recent-projects",recentBody="{\"tenant\":\"work-only\",\"project\":\"p\"}";
                    mvc.perform(post(recentPath).contentType(MediaType.APPLICATION_JSON).content(recentBody)).andExpect(status().isUnauthorized());
                    mvc.perform(post(recentPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(recentBody)).andExpect(status().isOk());
                    mvc.perform(get(recentPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].name").value("测试项目"));
                    mvc.perform(get(recentPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"alice","VIEW");
                    mvc.perform(get(recentPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(post(recentPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(recentBody)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice","VIEW");
                    mvc.perform(get("/api/v1/my/tenants")).andExpect(status().isUnauthorized());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice","MANAGE_PROJECT");
                    jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"private-parent","保密上级项目",ISSUER,"alice");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"private-parent",ISSUER,"alice","VIEW");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"private-parent",ISSUER,"alice","MANAGE_PROJECT");
                    String projectHierarchyPath="/api/v1/tenants/work-only/projects/p/hierarchy", projectHierarchyRequest=UUID.randomUUID().toString();
                    String projectHierarchyBody="{\"parentId\":\"private-parent\",\"expectedRevision\":0,\"requestId\":\""+projectHierarchyRequest+"\"}";
                    mvc.perform(put(projectHierarchyPath).contentType(MediaType.APPLICATION_JSON).content(projectHierarchyBody)).andExpect(status().isUnauthorized());
                    mvc.perform(put(projectHierarchyPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(projectHierarchyBody)).andExpect(status().isForbidden());
                    mvc.perform(put(projectHierarchyPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(projectHierarchyBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.parent.localId").value("private-parent")).andExpect(jsonPath("$.result.revision").value(1));
                    mvc.perform(put(projectHierarchyPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(projectHierarchyBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    String projectChildrenPath="/api/v1/tenants/work-only/projects/private-parent/hierarchy/children";
                    mvc.perform(get(projectChildrenPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(projectChildrenPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].project.localId").value("p")).andExpect(jsonPath("$.result.incomplete").value(false));
                    mvc.perform(get("/api/v1/my/search").param("keyword","不存在").param("tenant","work-only").param("project","private-parent").param("descendants","true").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(false));
                    mvc.perform(get("/api/v1/my/search").param("keyword","不存在").param("tenant","work-only").param("project","private-parent").param("descendants","true").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/time-entries").param("projectTenant","work-only").param("projectId","private-parent").param("descendants","true").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(false));
                    mvc.perform(get("/api/v1/my/time-entries").param("projectTenant","work-only").param("projectId","private-parent").param("descendants","true").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(projectHierarchyPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.parent").doesNotExist()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-parent"))));
                    mvc.perform(put(projectHierarchyPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"parentId\":null,\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isConflict());
                    mvc.perform(put(projectHierarchyPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"parentId\":null,\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isOk());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=?",tenant.value(),"private-parent");jdbc.update("DELETE FROM project_catalog WHERE tenant_id=? AND project_id=?",tenant.value(),"private-parent");
                    String versionPath="/api/v1/tenants/work-only/projects/p/versions",versionId=UUID.randomUUID().toString(),versionBody="{\"id\":\""+versionId+"\",\"name\":\"V1.0\",\"plannedDate\":\"2026-12-31\"}";
                    mvc.perform(post(versionPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(versionBody)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",secondTenant.value(),ISSUER,"alice-other-tenant","ACTIVE");
                    String candidatePath="/api/v1/tenants/work-only/projects/p/member-candidates";
                    mvc.perform(get(candidatePath).param("query","alice")).andExpect(status().isUnauthorized());
                    mvc.perform(get(candidatePath).param("query","alice").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(candidatePath).param("query","alice").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].subject").value("alice")).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("alice-other-tenant"))));
                    String grantedPath="/api/v1/tenants/work-only/projects/p/members/granted";
                    mvc.perform(get(grantedPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(grantedPath).param("limit","1").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value("alice")).andExpect(jsonPath("$.result.items[0].active").value(true)).andExpect(jsonPath("$.result.nextCursor.subject").value("alice"));
                    mvc.perform(get(grantedPath).param("limit","1").param("afterIssuer",ISSUER).param("afterSubject","alice").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].subject").value("bob"));
                    mvc.perform(get(grantedPath).param("afterSubject","alice").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(post(versionPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(versionBody)).andExpect(status().isOk());
                    mvc.perform(get(versionPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].name").value("V1.0"));
                    String editVersion=UUID.randomUUID().toString(),editRequest=UUID.randomUUID().toString();
                    mvc.perform(post(versionPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+editVersion+"\",\"name\":\"待编辑版本\"}")).andExpect(status().isOk());
                    String editVersionPath=versionPath+"/"+editVersion,editBody="{\"requestId\":\""+editRequest+"\",\"expectedRevision\":1,\"name\":\"已编辑版本\",\"plannedDate\":\"2026-12-20\"}";
                    mvc.perform(put(editVersionPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(editBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(2));
                    mvc.perform(put(editVersionPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(editBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.name").value("已编辑版本"));
                    mvc.perform(put(editVersionPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(editBody.replace("已编辑版本","不同内容"))).andExpect(status().isConflict());
                    mvc.perform(put(editVersionPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(editBody)).andExpect(status().isForbidden());
                    mvc.perform(get(editVersionPath+"/history").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(2));
                    String versionTransition="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":1,\"target\":\"RELEASED\"}";
                    mvc.perform(post(versionPath+"/"+versionId+"/transition").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(versionTransition)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("RELEASED"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/versions").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String iterations="/api/v1/tenants/work-only/projects/p/iterations",iterationId=UUID.randomUUID().toString();
                    String iterationBody="{\"id\":\""+iterationId+"\",\"name\":\"第一迭代\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-14\"}";
                    mvc.perform(get(iterations)).andExpect(status().isUnauthorized());
                    mvc.perform(post(iterations).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(iterationBody)).andExpect(status().isForbidden());
                    mvc.perform(post(iterations).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(iterationBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("PLANNED"));
                    mvc.perform(get(iterations).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(iterationId));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/iterations").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String iterationStart="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRevision\":1,\"target\":\"ACTIVE\"}";
                    mvc.perform(post(iterations+"/"+iterationId+"/transition").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(iterationStart)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("ACTIVE"));
                    mvc.perform(post(iterations+"/"+iterationId+"/transition").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(iterationStart)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(2));
                    mvc.perform(get("/api/v1/my/tenants").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value("work-only"));
                    mvc.perform(get("/api/v1/my/tenants").param("subject", "alice").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].id.value").value("work-only"));
                    String path = "/api/v1/tenants/work-only/projects/p/work-items";

                    String itemId = UUID.randomUUID().toString();
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + itemId + "\",\"title\":\"无需 AI 的工作项\"}")).andExpect(status().isOk());
                    String summary=path+"/summary/status";
                    String activity=path+"/activity/status";
                    mvc.perform(get(activity)).andExpect(status().isUnauthorized());
                    mvc.perform(get(activity).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/activity/status").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(summary)).andExpect(status().isUnauthorized());
                    mvc.perform(get(summary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].type").value("TASK")).andExpect(jsonPath("$.result[0].status").value("TODO")).andExpect(jsonPath("$.result[0].count").value(1));
                    String summaryV2=path+"/summary/status-v2";
                    jdbc.update("UPDATE work_items SET status='todo' WHERE tenant_id=? AND project_id=? AND id=?",tenant.value(),"p",itemId);
                    mvc.perform(get(summaryV2).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].status").value("UNKNOWN")).andExpect(jsonPath("$.result[0].count").value(1));
                    mvc.perform(get(summaryV2+"/unknown").param("type","TASK").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(itemId)).andExpect(jsonPath("$.result.items[0].rawStatus").value("todo"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/summary/status-v2/unknown").param("type","TASK").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/summary/status-v2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("UPDATE work_items SET status='TODO' WHERE tenant_id=? AND project_id=? AND id=?",tenant.value(),"p",itemId);
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/summary/status").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get(summary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(activity).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");
                    String codePath=path+"/"+itemId+"/code-references", codeId=UUID.randomUUID().toString();
                    String codeBody="{\"id\":\""+codeId+"\",\"repository\":\"https://git.example.com/team/repo\",\"revision\":\"0123456789012345678901234567890123456789\",\"commitUrl\":\"https://git.example.com/team/repo/commit/0123456789012345678901234567890123456789\"}";
                    String gitlabMismatch="{\"id\":\""+UUID.randomUUID()+"\",\"repository\":\"https://git.example.com/team/repo\",\"revision\":\""+"a".repeat(40)+"\",\"commitUrl\":\"https://git.example.com/team/other/-/commit/"+"a".repeat(40)+"\"}";
                    mvc.perform(post(codePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(gitlabMismatch)).andExpect(status().isBadRequest());
                    mvc.perform(get(codePath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(codePath)).andExpect(status().isUnauthorized());
                    mvc.perform(post(codePath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(codeBody)).andExpect(status().isForbidden());
                    mvc.perform(post(codePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(codeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(codeId));
                    mvc.perform(post(codePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(codeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(codeId));
                    mvc.perform(get(codePath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    String revokeBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"关联错误\"}";
                    mvc.perform(post(codePath+"/"+codeId+"/revoke").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(revokeBody)).andExpect(status().isForbidden());
                    mvc.perform(post(codePath+"/"+codeId+"/revoke").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(revokeBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revokeReason").value("关联错误"));
                    mvc.perform(post(codePath+"/"+codeId+"/revoke").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(revokeBody)).andExpect(status().isOk());
                    mvc.perform(get(codePath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].revokeReason").value("关联错误"));
                    String itemTarget=path+"/"+itemId+"/target-version",itemTargetBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedItemRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""+versionId+"\",\"targetRevision\":2}";
                    String itemIteration=path+"/"+itemId+"/iteration",itemIterationBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedItemRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""+iterationId+"\",\"targetRevision\":2}";
                    mvc.perform(put(itemIteration).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(itemIterationBody)).andExpect(status().isForbidden());
                    mvc.perform(put(itemIteration).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(itemIterationBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(iterationId));
                    mvc.perform(put(itemIteration).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(itemIterationBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    mvc.perform(get(path+"/by-iteration/"+iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(itemId));
                    mvc.perform(get(path+"/page").param("iterationId",iterationId).param("status","TODO").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(itemId));
                    mvc.perform(get(path+"/planned-page").param("iterationId",iterationId).param("status","TODO").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(itemId)).andExpect(jsonPath("$.result.items[0].priority").value("NORMAL"));
                    mvc.perform(get(path+"/planned-page").param("priority","HIGH").param("iterationId",iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/planned-page").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/page").param("iterationId",iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(path+"/by-iteration/"+iterationId+"/summary")).andExpect(status().isUnauthorized());
                    mvc.perform(get(path+"/by-iteration/"+iterationId+"/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].type").value("TASK")).andExpect(jsonPath("$.result.items[0].count").value(1));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/by-iteration/"+iterationId+"/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/by-iteration/"+iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(put(itemTarget).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(itemTargetBody)).andExpect(status().isForbidden());
                    mvc.perform(put(itemTarget).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(itemTargetBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(versionId));
                    mvc.perform(put(itemTarget).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(itemTargetBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    mvc.perform(get(itemTarget).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetName").value("V1.0"));
                    String versionWorkItems=path+"/by-target-version/"+versionId;
                    mvc.perform(get(versionWorkItems).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(itemId)).andExpect(jsonPath("$.result.items[0].title").value("无需 AI 的工作项"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/by-target-version/"+versionId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(versionWorkItems).param("limit","101").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());

                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/"+itemId+"/target-version").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String estimateItem = UUID.randomUUID().toString();
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + estimateItem + "\",\"title\":\"估算任务\"}")).andExpect(status().isOk());
                    String estimatePath = path + "/" + estimateItem + "/estimate";
                    mvc.perform(get(estimatePath)).andExpect(status().isUnauthorized());
                    mvc.perform(get(estimatePath).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.hours").doesNotExist());
                    mvc.perform(put(estimatePath).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"hours\":5}")) .andExpect(status().isForbidden());
                    mvc.perform(put(estimatePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1}")) .andExpect(status().isBadRequest());
                    mvc.perform(put(estimatePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"hours\":5.5}")) .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(estimatePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"clear\":true}")) .andExpect(status().isConflict());
                    mvc.perform(put(estimatePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"clear\":true}")) .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(get(estimatePath + "/history").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    String defectId = UUID.randomUUID().toString(); String defectPath = path + "/" + defectId;
                    mvc.perform(post(path).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + defectId + "\",\"title\":\"缺陷\",\"type\":\"DEFECT\"}")).andExpect(status().isOk());
                    mvc.perform(put(defectPath + "/assignee").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\"" + ISSUER + "\",\"subject\":\"alice\"}")).andExpect(status().isOk());
                    mvc.perform(patch(defectPath + "/status").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
                    mvc.perform(patch(defectPath + "/status").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3,\"status\":\"DONE\"}")).andExpect(status().isBadRequest());
                    mvc.perform(patch(defectPath + "/status").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3,\"status\":\"READY_FOR_TEST\"}")).andExpect(status().isBadRequest());
                    String handoff = "{\"expectedVersion\":3,\"reviewerIssuer\":\"" + ISSUER + "\",\"reviewerSubject\":\"bob\"}";
                    mvc.perform(post(defectPath + "/submit-verification").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(handoff)).andExpect(status().isBadRequest());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "VERIFY_DEFECT");
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/members/choices").param("purpose", "verification").param("query", "bob").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value("bob"));
                    mvc.perform(post(defectPath + "/submit-verification").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(handoff)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("bob"));
                    mvc.perform(get(path + "/mine").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(defectId)));
                    String failedVerification = "{\"expectedVersion\":4,\"result\":\"FAIL\",\"notes\":\"仍然失败\"}";
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(failedVerification)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("alice"));
                    mvc.perform(get(path + "/mine").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(defectId)));
                    mvc.perform(post(defectPath + "/submit-verification").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(handoff.replace("\"expectedVersion\":3", "\"expectedVersion\":5"))).andExpect(status().isOk());
                    String verification = "{\"expectedVersion\":6,\"result\":\"PASS\",\"notes\":\"测试环境验证通过\"}";
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(verification)).andExpect(status().isForbidden());
                    mvc.perform(post(defectPath + "/verification").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(verification)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("DONE"));
                    mvc.perform(get(defectPath + "/verification").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[1].notes").value("测试环境验证通过"));
                    String timePath = "/api/v1/tenants/work-only/projects/p/time-entries";
                    String timeId = UUID.randomUUID().toString();
                    String timeBody = "{\"id\":\"" + timeId + "\",\"workItemId\":\"" + itemId + "\",\"workDate\":\"2026-11-19\",\"hours\":1.5,\"activity\":\"研发\",\"description\":\"实现接口\"}";
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "LOG_TIME");
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody)).andExpect(status().isOk());
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody)).andExpect(status().isOk());
                    String activityPath="/api/v1/tenants/work-only/projects/p/time-activities";String activityId=UUID.randomUUID().toString();String activityBody="{\"id\":\""+activityId+"\",\"name\":\"研发\"}";
                    mvc.perform(get(activityPath)).andExpect(status().isUnauthorized());
                    mvc.perform(post(activityPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(activityBody)).andExpect(status().isForbidden());
                    mvc.perform(post(activityPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(activityBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(activityId)).andExpect(jsonPath("$.result.name").value("研发")).andExpect(jsonPath("$.result.active").value(true)).andExpect(jsonPath("$.result.version").value(1));
                    mvc.perform(get(activityPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].name").value("研发"));
                    mvc.perform(put(activityPath+"/policy").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"strict\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.strict").value(true));
                    mvc.perform(post(timePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody.replace(timeId,UUID.randomUUID().toString()).replace("研发","未配置"))).andExpect(status().isBadRequest());
                    mvc.perform(post(timePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody)).andExpect(status().isOk());
                    mvc.perform(put(activityPath+"/policy").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"strict\":false}")).andExpect(status().isConflict());
                    mvc.perform(put(activityPath+"/policy").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"strict\":false}")).andExpect(status().isOk());
                    mvc.perform(get(activityPath+"/history")).andExpect(status().isUnauthorized());
                    mvc.perform(get(activityPath+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(activityPath+"/history").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(3)).andExpect(jsonPath("$.result.items[0].action").value("STRICT_DISABLED")).andExpect(jsonPath("$.result.items[0].actorSubject").value("alice"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/time-activities/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(timeBody.replace("1.5", "2.5"))).andExpect(status().isConflict());
                    mvc.perform(get(timePath).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(0));
                    mvc.perform(get(timePath).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(1));
                    mvc.perform(get(timePath + "/page?from=2026-11-01&to=2026-11-30").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    mvc.perform(get("/api/v1/my/time-entries")).andExpect(status().isUnauthorized());
                    mvc.perform(get("/api/v1/my/time-entries/projects")).andExpect(status().isUnauthorized());
                    mvc.perform(get("/api/v1/my/time-entries/projects").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].name",org.hamcrest.Matchers.hasItem("测试项目")));
                    mvc.perform(get("/api/v1/my/time-entries/export")).andExpect(status().isUnauthorized());
                    mvc.perform(get("/api/v1/my/time-entries").param("from", "2026-11-01").param("to", "2026-11-30").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].entry.id").value(timeId)).andExpect(jsonPath("$.result.items[0].project.name").value("测试项目"))
                            .andExpect(jsonPath("$.result.items[0].workItemTitle").value("无需 AI 的工作项"));
                    mvc.perform(get("/api/v1/my/time-entries").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))", secondTenant.value(), "q", "第二项目", ISSUER, "alice");
                    for (var permission : List.of("VIEW", "CREATE_WORK_ITEM", "LOG_TIME")) jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", secondTenant.value(), "q", ISSUER, "alice", permission);
                    String secondItem = UUID.randomUUID().toString(); String secondEntry = UUID.randomUUID().toString();
                    mvc.perform(post("/api/v1/tenants/zz-private/projects/q/work-items").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + secondItem + "\",\"title\":\"第二项目任务\"}")).andExpect(status().isOk());
                    mvc.perform(post("/api/v1/tenants/zz-private/projects/q/time-entries").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content(timeBody.replace(timeId, secondEntry).replace(itemId, secondItem).replace("2026-11-19", "2026-11-20").replace("研发", "测试"))).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/time-entries").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(2)).andExpect(jsonPath("$.result.items[0].entry.id").value(secondEntry))
                            .andExpect(jsonPath("$.result.items[0].workItemTitle").value("第二项目任务"))
                            .andExpect(jsonPath("$.result.items[1].workItemTitle").value("无需 AI 的工作项"));
                    mvc.perform(get("/api/v1/my/time-entries").param("activity","研发").param("status","active").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].entry.id").value(timeId));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("activity","研发").param("status","active").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(timeId))).andExpect(content().string(org.hamcrest.Matchers.containsString("无需 AI 的工作项"))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(secondEntry))));
                    mvc.perform(get("/api/v1/my/time-entries").param("activity","研发").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/my/time-entries").param("projectTenant","zz-private").param("projectId","q").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].entry.id").value(secondEntry));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("projectTenant","zz-private").param("projectId","q").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(secondEntry))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(timeId))));
                    mvc.perform(get("/api/v1/my/time-entries").param("to", "2026-11-19").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].entry.id").value(timeId));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("to", "2026-11-19").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(timeId)))
                            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(secondEntry))))
                            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("第二项目任务"))));
                    mvc.perform(get("/api/v1/my/time-entries/export").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(timeId))));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?", secondTenant.value(), "q", ISSUER, "alice", "VIEW");
                    mvc.perform(get("/api/v1/my/time-entries/projects").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("第二项目"))));
                    mvc.perform(get("/api/v1/my/time-entries").param("projectTenant","zz-private").param("projectId","q").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(true)).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(secondEntry))));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("projectTenant","zz-private").param("projectId","q").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(secondEntry))));
                    mvc.perform(get("/api/v1/my/time-entries").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1))
                            .andExpect(jsonPath("$.result.items[0].workItemTitle").value("无需 AI 的工作项"))
                            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("第二项目任务"))));
                    mvc.perform(get("/api/v1/my/time-entries/export").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(timeId)))
                            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(secondEntry))));
                    String correction = "{\"expectedVersion\":1,\"workDate\":\"2026-11-19\",\"hours\":2,\"activity\":\"研发\",\"description\":\"更正内容\",\"reason\":\"遗漏工时\"}";
                    mvc.perform(put(timePath + "/" + timeId).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(correction)).andExpect(status().isForbidden());
                    mvc.perform(put(timePath + "/" + timeId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(correction)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(timePath + "/" + timeId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(correction)).andExpect(status().isConflict());
                    mvc.perform(get(timePath + "/" + timeId + "/history").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("遗漏工时"));
                    mvc.perform(get(timePath + "/summary").header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    mvc.perform(get(timePath + "/summary").param("workItemId", itemId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "VIEW_PROJECT_TIME");
                    mvc.perform(get(timePath + "/summary").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.hours").value(2.0));
                    mvc.perform(get(timePath + "/summary").param("workItemId", itemId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.hours").value(2.0)).andExpect(jsonPath("$.result.entryCount").value(1));
                    mvc.perform(get(timePath + "/project-page").param("activity","研发").param("activeOnly","true").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    mvc.perform(get(timePath + "/project-page").param("activity","测试").param("activeOnly","true").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(timePath + "/summary").param("workItemId", estimateItem).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.entryCount").value(0));
                    mvc.perform(post(timePath + "/" + timeId + "/void").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"reason\":\"重复登记\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.voided").value(true));
                    mvc.perform(get("/api/v1/my/time-entries").param("status","active").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/my/time-entries").param("status","voided").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].entry.id").value(timeId));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("status","active").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(timeId))));
                    mvc.perform(get("/api/v1/my/time-entries/export").param("status","voided").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(timeId)));

                    mvc.perform(get(timePath + "/" + timeId + "/project-history").param("actorIssuer", ISSUER).param("actorSubject", "alice").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(timePath + "/" + timeId + "/project-history").param("actorIssuer", ISSUER).param("actorSubject", "alice").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(get(timePath + "/summary").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.entryCount").value(0));
                    mvc.perform(get(timePath + "/project-page").param("activity","研发").param("activeOnly","true").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(timePath + "/project-export").param("activity","研发").param("activeOnly","true").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(timeId))));
                    mvc.perform(get(timePath + "/summary").param("workItemId", itemId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.entryCount").value(0));
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "LOG_TIME");
                    String bobId = UUID.randomUUID().toString(); String bobBody = timeBody.replace(timeId, bobId);
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(bobBody)).andExpect(status().isOk());
                    String managedCorrection = correction.substring(0, correction.length() - 1) + ",\"requestId\":\""+UUID.randomUUID()+"\",\"actorIssuer\":\"" + ISSUER + "\",\"actorSubject\":\"bob\"}";
                    mvc.perform(put(timePath + "/" + bobId + "/project-correction").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(managedCorrection)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "MANAGE_PROJECT_TIME");
                    mvc.perform(put(timePath + "/" + bobId + "/project-correction").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(managedCorrection)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(timePath + "/" + bobId + "/project-correction").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(managedCorrection)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(get(timePath + "/" + bobId + "/project-history").param("actorIssuer", ISSUER).param("actorSubject", "bob").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].actorSubject").value("alice"));
                    String managedVoid = "{\"expectedVersion\":2,\"reason\":\"重复登记\",\"actorIssuer\":\"" + ISSUER + "\",\"actorSubject\":\"bob\"}";
                    mvc.perform(post(timePath + "/" + bobId + "/project-void").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(managedVoid)).andExpect(status().isOk()).andExpect(jsonPath("$.result.voided").value(true));
                    mvc.perform(get(timePath + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].entry.voided").value(true));
                    String exportId = UUID.randomUUID().toString();
                    mvc.perform(post(timePath).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(timeBody.replace(timeId, exportId).replace("实现接口", "=1+1"))).andExpect(status().isOk());
                    mvc.perform(get(timePath + "/project-export").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(timePath + "/project-export").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/csv"))).andExpect(content().string(org.hamcrest.Matchers.containsString("\"'=1+1\"")));
                    mvc.perform(put(path + "/" + itemId + "/assignee").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"issuer\":\"" + ISSUER + "\",\"subject\":\"bob\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("bob"));
                    String ackPath=path+"/"+itemId+"/acknowledgement",ackBody="{\"assignmentVersion\":2,\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(get(ackPath)).andExpect(status().isUnauthorized());
                    mvc.perform(get(ackPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.acknowledged").value(false)).andExpect(jsonPath("$.result.canAcknowledge").value(true));
                    mvc.perform(get(ackPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.canAcknowledge").value(false));
                    mvc.perform(post(ackPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(ackBody)).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].acknowledged",org.hamcrest.Matchers.hasItem(false)));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","work-only").param("project","p").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].acknowledged",org.hamcrest.Matchers.hasItem(false)));
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","work-only").param("project","other").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","work-only").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get("/api/v1/my/work-items").param("before",UUID.randomUUID().toString()).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get("/api/v1/my/work-items").param("tenant","work-only").param("project","p").param("before",UUID.randomUUID().toString()).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(post(ackPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(ackBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.acknowledged").value(true));
                    mvc.perform(get(ackPath+"/history")).andExpect(status().isUnauthorized());
                    mvc.perform(get(ackPath+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].actorSubject").value("bob")).andExpect(jsonPath("$.result.items[0].assignmentVersion").value(2));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].acknowledged",org.hamcrest.Matchers.hasItem(true)));
                    mvc.perform(post(ackPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(ackBody)).andExpect(status().isOk());
                    mvc.perform(get(path + "/mine").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(path + "/mine").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id.value", org.hamcrest.Matchers.hasItem(itemId)));
                    mvc.perform(get(path + "/mine").param("assigneeSubject", "alice").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id.value", org.hamcrest.Matchers.hasItem(itemId)));
                    String deferredPath="/api/v1/my/deferred-work-items/work-only/p/"+itemId,deferredRequest=UUID.randomUUID().toString(),deferredBody="{\"deferred\":true,\"requestId\":\""+deferredRequest+"\"}";
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(deferredBody)).andExpect(status().isForbidden());
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(deferredBody)).andExpect(status().isOk());
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(deferredBody)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].deferred",org.hamcrest.Matchers.hasItem(true)));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].iterationName",org.hamcrest.Matchers.hasItem("第一迭代"))).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].iterationAvailable",org.hamcrest.Matchers.hasItem(true)));
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"deferred\":false,\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isOk());
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(deferredBody)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].deferred",org.hamcrest.Matchers.hasItem(false)));
                    var orderMapper=new com.fasterxml.jackson.databind.ObjectMapper();var portfolioJson=mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();var portfolioResult=orderMapper.readTree(portfolioJson).path("result");var orderInput=orderMapper.createObjectNode();orderInput.put("expectedRevision",portfolioResult.path("orderRevision").asLong());orderInput.put("requestId",UUID.randomUUID().toString());var orderItems=orderInput.putArray("items");for(var row:portfolioResult.path("items")){var key=orderItems.addObject();key.put("tenant",row.path("project").path("project").path("tenantId").path("value").asText());key.put("project",row.path("project").path("project").path("localId").asText());key.put("id",row.path("item").path("id").path("value").asText());}String orderBody=orderMapper.writeValueAsString(orderInput),orderPath="/api/v1/my/work-item-order";
                    mvc.perform(put(orderPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(orderBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value(1));
                    mvc.perform(put(orderPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(orderBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value(1));
                    var wrongOrder=orderInput.deepCopy();wrongOrder.put("requestId",UUID.randomUUID().toString());wrongOrder.withArray("items").addObject().put("tenant","work-only").put("project","other").put("id",UUID.randomUUID().toString());
                    mvc.perform(put(orderPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(orderMapper.writeValueAsString(wrongOrder))).andExpect(status().isConflict());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.orderRevision").value(1)).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+itemId+"')].manualRank",org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.greaterThanOrEqualTo(0))));
                    String savedViewId=UUID.randomUUID().toString(),savedViewRequest=UUID.randomUUID().toString(),savedViewsPath="/api/v1/my/work-item-views";
                    String savedViewBody="{\"expectedRevision\":0,\"requestId\":\""+savedViewRequest+"\",\"view\":{\"id\":\""+savedViewId+"\",\"name\":\"我的项目筛选\",\"filters\":{\"status\":\"unfinished\",\"tenant\":\"work-only\",\"project\":\"p\",\"type\":\"ALL\",\"priority\":\"ALL\",\"deadline\":\"upcoming\",\"sort\":\"manual\",\"keyword\":\"\",\"iterationId\":\""+iterationId+"\",\"acknowledgement\":\"pending\",\"dependency\":\"waiting\",\"descendants\":true}}}";
                    mvc.perform(put(savedViewsPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(savedViewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value(1));
                    mvc.perform(put(savedViewsPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(savedViewBody)).andExpect(status().isOk());
                    mvc.perform(get(savedViewsPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(savedViewsPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].name").value("我的项目筛选")).andExpect(jsonPath("$.result.items[0].filters.iterationId").value(iterationId)).andExpect(jsonPath("$.result.items[0].filters.acknowledgement").value("pending")).andExpect(jsonPath("$.result.items[0].filters.dependency").value("waiting")).andExpect(jsonPath("$.result.items[0].filters.deadline").value("upcoming")).andExpect(jsonPath("$.result.items[0].filters.descendants").value(true));
                    mvc.perform(put(savedViewsPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(savedViewBody.replace("waiting","ready"))).andExpect(status().isConflict());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/mine").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?", tenant.value(), "p", ISSUER, "bob", "VIEW");
                    mvc.perform(get(ackPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(ackPath+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(ackPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(ackBody)).andExpect(status().isForbidden());
                    mvc.perform(get(savedViewsPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0)).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("我的项目筛选"))));
                    mvc.perform(put(savedViewsPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(savedViewBody)).andExpect(status().isForbidden());
                    mvc.perform(put(orderPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(orderBody)).andExpect(status().isConflict());
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(itemId))));
                    mvc.perform(put(deferredPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"deferred\":false,\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isForbidden());
                    mvc.perform(get(path + "/mine").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "VIEW");
                    String deleteViewBody="{\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"id\":\""+savedViewId+"\"}";
                    mvc.perform(post(savedViewsPath+"/delete").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(deleteViewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value(2));
                    mvc.perform(post(savedViewsPath+"/delete").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(deleteViewBody)).andExpect(status().isOk());
                    mvc.perform(get(savedViewsPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(path).header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk());
                    String workbenchPreferences="/api/v1/my/workbench/preferences",preferenceBody="{\"expectedRevision\":0,\"requestId\":\""+UUID.randomUUID()+"\",\"preset\":\"product\",\"order\":[\"requirement-acceptance\",\"work-items\"],\"hidden\":[\"design-reviews\"]}";
                    mvc.perform(get(workbenchPreferences).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(0));
                    mvc.perform(put(workbenchPreferences).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(preferenceBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    mvc.perform(put(workbenchPreferences).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(preferenceBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    String searchLayout="{\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"preset\":\"default\",\"order\":[\"work-items\",\"personal-search\"],\"hidden\":[\"personal-search\"]}";
                    mvc.perform(put(workbenchPreferences).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(searchLayout)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(2));
                    mvc.perform(get(workbenchPreferences).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.hidden[0]").value("personal-search"));
                    mvc.perform(get(workbenchPreferences).param("subject","alice").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(0));
                    mvc.perform(get(workbenchPreferences)).andExpect(status().isUnauthorized());
                    String requirements = "/api/v1/tenants/work-only/projects/p/requirements";
                    String requirementId = UUID.randomUUID().toString();
                    String initial = "{\"id\":\"" + requirementId + "\",\"title\":\"人工需求\",\"description\":\"无 AI 也可使用\"}";
                    mvc.perform(post(requirements).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(initial))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","UNKNOWN").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String requirementSummary=requirements+"/lifecycle/summary";
                    String requirementActivity=requirements+"/activity/status";
                    mvc.perform(get(requirementActivity)).andExpect(status().isUnauthorized());
                    mvc.perform(get(requirementActivity).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(0));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/activity/status").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(requirementSummary)).andExpect(status().isUnauthorized());
                    mvc.perform(get(requirementSummary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.PLANNED").value(1));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/lifecycle/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(requirementId))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("无 AI 也可使用"))));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","REQUIREMENT").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(requirementId)));
                    mvc.perform(get("/api/v1/my/search/projects").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("测试项目")));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","REQUIREMENT").param("tenant","work-only").param("project","p").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(false)).andExpect(content().string(org.hamcrest.Matchers.containsString(requirementId)));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("tenant","work-only").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","WORK_ITEM").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(requirementId))));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","INVALID").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get("/api/v1/my/search").param("keyword","无需 AI").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(itemId)));
                    mvc.perform(get("/api/v1/my/search").param("keyword","缺陷").param("kind","DEFECT").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(defectId))).andExpect(content().string(org.hamcrest.Matchers.containsString("DEFECT")));
                    mvc.perform(get("/api/v1/my/search").param("keyword","缺陷").param("kind","TASK").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(defectId))));
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","DEFECT").param("keyword","缺陷").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(defectId));
                    mvc.perform(get("/api/v1/my/search").param("keyword"," ").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get(requirementSummary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(requirementActivity).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(requirementId))));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","REQUIREMENT").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(requirementId))));
                    mvc.perform(get("/api/v1/my/search").param("keyword","人工").param("kind","REQUIREMENT").param("tenant","work-only").param("project","p").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(true)).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(requirementId))));
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","REQUIREMENT").param("keyword","人工").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");
                    String lifecycle=requirements+"/"+requirementId+"/lifecycle";
                    mvc.perform(get(lifecycle).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("PLANNED"));
                    String startLifecycle="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementVersion\":1,\"expectedRevision\":0,\"target\":\"IN_PROGRESS\",\"note\":\"\"}";
                    mvc.perform(post(lifecycle).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(startLifecycle)).andExpect(status().isForbidden());
                    mvc.perform(post(lifecycle).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(startLifecycle)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
                    String readyLifecycle="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementVersion\":1,\"expectedRevision\":1,\"target\":\"READY_FOR_ACCEPTANCE\",\"note\":\"\"}";
                    mvc.perform(post(lifecycle).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(readyLifecycle)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/members/choices").param("purpose","requirement-acceptance").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.hasItem("alice"))).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("bob"))));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","UNASSIGNED_ACCEPTANCE").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id",org.hamcrest.Matchers.hasItem(requirementId)));
                    String ownerPath=requirements+"/"+requirementId+"/acceptance-owner",ownerBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementVersion\":1,\"expectedRevision\":0,\"issuer\":\""+ISSUER+"\",\"subject\":\"alice\"}";
                    mvc.perform(put(ownerPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(ownerBody)).andExpect(status().isForbidden());
                    mvc.perform(put(ownerPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(ownerBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.subject").value("alice"));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","UNASSIGNED_ACCEPTANCE").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(requirementId))));
                    mvc.perform(get(ownerPath+"/mine").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(requirementId));
                    mvc.perform(get(ownerPath+"/mine").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/requirement-acceptances").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].requirement.id",org.hamcrest.Matchers.hasItem(requirementId)));
                    mvc.perform(get("/api/v1/my/requirement-acceptances").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String acceptLifecycle="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementVersion\":1,\"expectedRevision\":2,\"target\":\"ACCEPTED\",\"note\":\"业务确认\"}";
                    mvc.perform(post(lifecycle).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(acceptLifecycle)).andExpect(status().isOk()).andExpect(jsonPath("$.result.acceptanceOutdated").value(false));
                    mvc.perform(get(ownerPath+"/mine").header("Authorization","Bearer "+signedToken())).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+requirementId+"/lifecycle").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String targetPath=requirements+"/"+requirementId+"/target-version",targetBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""+versionId+"\",\"targetRevision\":2}";
                    String iterationPath=requirements+"/"+requirementId+"/iteration",iterationLinkBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"targetId\":\""+iterationId+"\",\"targetRevision\":2}";
                    mvc.perform(put(iterationPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(iterationLinkBody)).andExpect(status().isForbidden());
                    mvc.perform(put(iterationPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(iterationLinkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(iterationId));
                    mvc.perform(get(requirements+"/by-iteration/"+iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(requirementId));
                    mvc.perform(get(requirements+"/by-iteration/"+iterationId+"/summary")).andExpect(status().isUnauthorized());
                    mvc.perform(get(requirements+"/by-iteration/"+iterationId+"/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.ACCEPTED").value(1));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/by-iteration/"+iterationId+"/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(requirements+"/lifecycle/page").param("iterationId",iterationId).param("status","ACCEPTED").param("keyword","人工").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(requirementId));mvc.perform(get(requirements+"/lifecycle/export.csv").param("iterationId",iterationId).param("status","ACCEPTED").param("keyword","人工").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(requirementId)));mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/lifecycle/export.csv").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/lifecycle/page").param("iterationId",iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/by-iteration/"+iterationId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(put(targetPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(targetBody)).andExpect(status().isForbidden());
                    mvc.perform(put(targetPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(targetBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(versionId));
                    mvc.perform(put(targetPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(targetBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(1));
                    mvc.perform(get(targetPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(versionId));
                    String versionRequirements=requirements+"/by-target-version/"+versionId;
                    mvc.perform(get(versionRequirements).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(requirementId)).andExpect(jsonPath("$.result.items[0].title").value("人工需求"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/by-target-version/"+versionId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(versionRequirements).param("limit","101").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());

                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+requirementId+"/target-version").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String designs="/api/v1/tenants/work-only/projects/p/design-artifacts", designId=UUID.randomUUID().toString();
                    String designBody="{\"id\":\""+designId+"\",\"requirementId\":\""+requirementId+"\",\"requirementVersion\":1,\"title\":\"登录原型\",\"url\":\"https://design.example.com/v1\",\"notes\":\"初版\"}";
                    mvc.perform(post(designs).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(designBody)).andExpect(status().isForbidden());
                    mvc.perform(post(designs).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1));
                    mvc.perform(get("/api/v1/my/search").param("keyword","登录原型").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(designId))).andExpect(content().string(org.hamcrest.Matchers.containsString("DESIGN_ARTIFACT"))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("https://design.example.com")))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("初版"))));
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","DESIGN_ARTIFACT").param("keyword","登录").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(designId)).andExpect(jsonPath("$.result.items[0].parentId").value(requirementId));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","DESIGN_ARTIFACT").param("keyword","登录").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get(designs).param("requirementId",requirementId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].title").value("登录原型"));
                    String designUpdate="{\"expectedVersion\":1,\"requirementId\":\""+requirementId+"\",\"requirementVersion\":1,\"title\":\"登录原型\",\"url\":\"https://design.example.com/v2\",\"notes\":\"第二版\"}";
                    mvc.perform(put(designs+"/"+designId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designUpdate)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(designs+"/"+designId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designUpdate)).andExpect(status().isConflict());
                    mvc.perform(get(designs+"/"+designId+"/versions").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(2));
                    mvc.perform(get(designs+"/"+designId+"/versions/1").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.url").value("https://design.example.com/v1"));
                    String attachments="/api/v1/tenants/work-only/projects/p/requirement-attachments",attachmentId=UUID.randomUUID().toString();var sampleFile=new org.springframework.mock.web.MockMultipartFile("file","notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    String workFiles="/api/v1/tenants/work-only/projects/p/work-item-attachments",workFileId=UUID.randomUUID().toString();
                    mvc.perform(multipart(workFiles).file(sampleFile).param("id",workFileId).param("workItemId",itemId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(multipart(workFiles).file(sampleFile).param("id",workFileId).param("workItemId",itemId).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(get(workFiles).param("workItemId",itemId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].filename").value("notes.txt"));
                    mvc.perform(get(workFiles+"/"+workFileId+"/download").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(content().bytes("hello".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    mvc.perform(post(workFiles+"/"+workFileId+"/delete").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\"}")).andExpect(status().isForbidden());
                    String workFileDelete="{\"requestId\":\""+UUID.randomUUID()+"\"}";mvc.perform(post(workFiles+"/"+workFileId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(workFileDelete)).andExpect(status().isOk());mvc.perform(post(workFiles+"/"+workFileId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(workFileDelete)).andExpect(status().isOk());
                    mvc.perform(multipart(attachments).file(sampleFile).param("id",attachmentId).param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(multipart(attachments).file(sampleFile).param("id",attachmentId).param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(get(attachments).param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].filename").value("notes.txt"));
                    mvc.perform(get(attachments+"/pending").param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(attachments+"/pending").param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String abandonedId=UUID.randomUUID().toString();var invalidFile=new org.springframework.mock.web.MockMultipartFile("file","invalid.txt","text/plain",new byte[]{0,1,2});
                    mvc.perform(multipart(attachments).file(invalidFile).param("id",abandonedId).param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(get(attachments+"/pending").param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(abandonedId));
                    mvc.perform(post(attachments+"/"+abandonedId+"/cancel-upload").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(get(attachments+"/"+attachmentId+"/download").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(content().bytes("hello".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirement-attachments/"+attachmentId+"/download").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String attachmentDelete="{\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(post(attachments+"/"+attachmentId+"/delete").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(attachmentDelete)).andExpect(status().isForbidden());
                    mvc.perform(post(attachments+"/"+attachmentId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(attachmentDelete)).andExpect(status().isOk());
                    mvc.perform(post(attachments+"/"+attachmentId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(attachmentDelete)).andExpect(status().isOk());
                    mvc.perform(get(attachments).param("requirementId",requirementId).param("requirementVersion","1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String designReviewId=UUID.randomUUID().toString();String designReviewBody="{\"id\":\""+designReviewId+"\",\"artifactVersion\":1,\"reviewerIssuer\":\""+ISSUER+"\",\"reviewerSubject\":\"bob\"}";
                    mvc.perform(post(designs+"/"+designId+"/reviews").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(designReviewBody)).andExpect(status().isForbidden());
                    mvc.perform(post(designs+"/"+designId+"/reviews").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designReviewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.artifactVersion").value(1));
                    mvc.perform(get("/api/v1/my/design-reviews").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].review.id").value(designReviewId));
                    mvc.perform(get(designs+"/reviews/mine/"+designReviewId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    String designConclusion="{\"requestId\":\""+UUID.randomUUID()+"\",\"decision\":\"CHANGES_REQUESTED\",\"notes\":\"调整授权流程\"}";
                    mvc.perform(post(designs+"/reviews/"+designReviewId+"/conclusion").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(designConclusion)).andExpect(status().isOk());
                    mvc.perform(post(designs+"/reviews/"+designReviewId+"/conclusion").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(designConclusion)).andExpect(status().isOk());
                    mvc.perform(get(designs+"/"+designId+"/reviews").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].notes").value("调整授权流程"));
                    String cancelledReview=UUID.randomUUID().toString();String designCancelBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"计划调整\"}";
                    mvc.perform(post(designs+"/"+designId+"/reviews").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+cancelledReview+"\",\"artifactVersion\":1,\"reviewerIssuer\":\""+ISSUER+"\",\"reviewerSubject\":\"bob\"}")).andExpect(status().isOk());
                    mvc.perform(post(designs+"/reviews/"+cancelledReview+"/cancel").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(designCancelBody)).andExpect(status().isForbidden());
                    mvc.perform(post(designs+"/reviews/"+cancelledReview+"/cancel").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designCancelBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("CANCELLED"));
                    mvc.perform(get(designs+"/reviews/"+cancelledReview+"/actions").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("计划调整"));
                    mvc.perform(get(designs+"/"+designId+"/reviews").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());

                    mvc.perform(post(designs).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designBody.replace(designId,UUID.randomUUID().toString()).replace("\"requirementVersion\":1","\"requirementVersion\":999"))).andExpect(status().isBadRequest());

                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/design-artifacts").param("requirementId",requirementId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(designs).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(designBody.replace(designId,UUID.randomUUID().toString()).replace("https://design.example.com/v1","javascript:alert(1)"))).andExpect(status().isBadRequest());

                    mvc.perform(post(requirements).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(initial))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(requirementId));
                    mvc.perform(post(requirements).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(initial))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(requirements).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result[0].title").value("人工需求"));
                    mvc.perform(get(requirements + "/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[0].id").value(requirementId));
                    mvc.perform(get(requirements + "/page").param("keyword", "人工").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[0].id").value(requirementId));
                    mvc.perform(get(requirements + "/page").param("keyword", "%").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(requirements + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(put(requirements + "/" + requirementId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"title\":\"人工修改\",\"description\":\"第二版\"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(get(lifecycle).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.acceptanceOutdated").value(true));
                    mvc.perform(get(requirements+"/lifecycle/batch").param("ids",requirementId,UUID.randomUUID().toString()).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result."+requirementId+".lifecycle.acceptanceOutdated").value(true)).andExpect(jsonPath("$.result."+requirementId+".ownerSubject").value("alice"));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","STALE").param("keyword","修改").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(requirementId));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","ACCEPTED").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(requirements+"/lifecycle/page").param("status","INVALID").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/lifecycle/page").param("status","STALE").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());

                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/lifecycle/batch").param("ids",requirementId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());

                    mvc.perform(put(requirements + "/" + requirementId).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":1,\"title\":\"覆盖\",\"description\":\"旧版本\"}"))
                            .andExpect(status().isConflict());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isForbidden());
                    mvc.perform(get(requirements + "/" + requirementId + "/versions").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(get(requirements + "/" + requirementId + "/versions/page").param("limit", "1").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].version").value(2)).andExpect(jsonPath("$.result.nextBefore").value(2));
                    mvc.perform(get(requirements + "/" + requirementId + "/versions/page").param("before", "2").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].version").value(1));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/" + requirementId + "/versions/page").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isForbidden());
                    String childId = UUID.randomUUID().toString();
                    String batch = "{\"requirementVersion\":2,\"tasks\":[{\"id\":\"" + childId + "\",\"title\":\"人工拆分任务\",\"planning\":{\"priority\":\"HIGH\"}}]}";
                    String decomposition = requirements + "/" + requirementId + "/manual-tasks";
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(batch))
                            .andExpect(status().isForbidden());
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batch))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batch))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(get(path + "/" + childId + "/plan").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.priority").value("HIGH"));
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batch.replace("HIGH", "LOW")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("CREATE_CONFLICT"));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?", tenant.value(), "p", ISSUER, "alice", "CREATE_WORK_ITEM");
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batch))
                            .andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "CREATE_WORK_ITEM");
                    mvc.perform(get(path + "/" + childId + "/requirement-link").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementVersion").value(2));
                    mvc.perform(get(requirements + "/" + requirementId + "/work-items").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(childId))
                            .andExpect(jsonPath("$.result.items[0].requirementVersion").value(2));
                    String inheritedId=UUID.randomUUID().toString();
                    String inheritedBatch="{\"requirementVersion\":2,\"tasks\":[{\"id\":\""+inheritedId+"\",\"title\":\"继承目标版本任务\"}],\"inheritTarget\":{\"linkRevision\":1,\"targetId\":\""+versionId+"\",\"targetRevision\":2}}";
                    mvc.perform(post(decomposition).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(inheritedBatch)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(post(decomposition).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(inheritedBatch)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(get(path+"/"+inheritedId+"/target-version").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.targetId").value(versionId));
                    mvc.perform(get(versionWorkItems).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id",org.hamcrest.Matchers.hasItem(inheritedId)));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/" + requirementId + "/work-items").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isForbidden());
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content(batch.replace("\"requirementVersion\":2", "\"requirementVersion\":1")))
                            .andExpect(status().isConflict());
                    String plannedId = UUID.randomUUID().toString();
                    String planned = "{\"requirementVersion\":2,\"tasks\":[{\"id\":\"" + plannedId + "\",\"title\":\"带计划任务\",\"planning\":{\"assigneeIssuer\":\"" + ISSUER + "\",\"assigneeSubject\":\"bob\",\"startDate\":\"2026-12-01\",\"dueDate\":\"2026-12-05\"}}]}";
                    String rejected = planned.replace(plannedId, UUID.randomUUID().toString()).replace("\"assigneeSubject\":\"bob\"", "\"assigneeSubject\":\"unavailable\"");
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(rejected)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("ASSIGNEE_UNAVAILABLE"));
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planned)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    String legacyReplay = "{\"requirementVersion\":2,\"tasks\":[{\"id\":\"" + plannedId + "\",\"title\":\"带计划任务\"}]}";
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(legacyReplay)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("CREATE_CONFLICT"));
                    mvc.perform(get(path + "/" + plannedId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("bob"));
                    mvc.perform(get(path + "/" + plannedId + "/plan").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value("2026-12-05"));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?", tenant.value(), "p", ISSUER, "bob", "VIEW");
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planned)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("ASSIGNEE_UNAVAILABLE"));
                    mvc.perform(get(path + "/" + plannedId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("bob"));
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "VIEW");
                    mvc.perform(put(path + "/" + plannedId + "/plan").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"title\":\"带计划任务\",\"priority\":\"HIGH\",\"startDate\":null,\"dueDate\":\"2026-12-10\"}")).andExpect(status().isOk());
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planned)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINKED"));
                    mvc.perform(get(path + "/" + plannedId + "/plan").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value("2026-12-10"));
                    mvc.perform(get(path + "/planned-page").param("keyword","带计划任务").param("dueFrom","2026-12-10").param("dueTo","2026-12-10").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].item.id.value").value(plannedId));
                    mvc.perform(get(path + "/planned-page").param("keyword","带计划任务").param("dueFrom","2026-12-11").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(path + "/planned-page").param("dueFrom","2026-12-11").param("dueTo","2026-12-10").header("Authorization", "Bearer " + signedToken())).andExpect(status().isBadRequest());
                    mvc.perform(delete(path + "/" + plannedId + "/requirement-link").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3}")).andExpect(status().isOk());
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planned)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].outcome").value("LINK_CONFLICT"));
                    mvc.perform(get(path + "/" + plannedId + "/requirement-link").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.link").doesNotExist());
                    mvc.perform(post(decomposition).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planned.replace("2026-12-05", "2026-11-01"))).andExpect(status().isBadRequest());
                    String conclusionUrl = requirements + "/" + requirementId + "/conclusions";
                    String conclusionBody = "{\"requestId\":\"" + UUID.randomUUID() + "\",\"expectedVersion\":2,\"body\":\"客户已确认\",\"source\":\"项目会议\"}";
                    mvc.perform(post(conclusionUrl).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(conclusionBody)).andExpect(status().isForbidden());
                    mvc.perform(post(conclusionUrl).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(conclusionBody))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(post(conclusionUrl).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(conclusionBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(post(conclusionUrl).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(conclusionBody.replace("客户已确认", "其他内容"))).andExpect(status().isConflict());
                    mvc.perform(get(conclusionUrl).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.items[0].body").value("客户已确认")).andExpect(jsonPath("$.result.items[0].source").value("项目会议"))
                            .andExpect(jsonPath("$.result.items[0].actorSubject").value("alice"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/" + requirementId + "/conclusions").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String testCases = "/api/v1/tenants/work-only/projects/p/test-cases";
                    String testId = UUID.randomUUID().toString();
                    String testBody = "{\"id\":\"" + testId + "\",\"title\":\"登录校验\",\"steps\":\"输入密码\",\"expected\":\"登录成功\",\"requirementId\":\"" + requirementId + "\",\"requirementVersion\":2}";
                    mvc.perform(post(testCases).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(testBody)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "MANAGE_TEST_CASES");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "alice", "EXECUTE_TESTS");
                    mvc.perform(post(testCases).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(testBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1));
                    mvc.perform(post(testCases).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(testBody)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/requirements/"+requirementId+"/test-cases").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(testId)).andExpect(jsonPath("$.result.items[0].requirementVersion").value(2));mvc.perform(get("/api/v1/tenants/work-only/projects/p/requirements/"+requirementId+"/test-cases/summary").param("version","2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.currentVersion").value(1));mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+requirementId+"/test-cases/summary").param("version","2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+requirementId+"/test-cases").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/search").param("keyword","登录校验").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(testId))).andExpect(content().string(org.hamcrest.Matchers.containsString("TEST_CASE"))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("输入密码"))));
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","TEST_CASE").param("keyword","登录").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(testId));
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get("/api/v1/my/search/project").param("tenant","work-only").param("project","p").param("kind","TEST_CASE").param("keyword","登录").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get(testCases).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].requirementVersion").value(2));
                    mvc.perform(get(testCases + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(testId));
                    mvc.perform(get(testCases + "/search").param("keyword","登录").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(testId));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/search").param("keyword","登录").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(testCases + "/" + testId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(1));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/" + testId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String planId=UUID.randomUUID().toString();
                    String planBody="{\"id\":\""+planId+"\",\"title\":\"登录回归\"}";
                    mvc.perform(post(testCases+"/plans").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(planBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/plans").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planBody)).andExpect(status().isOk());
                    String cancelledPlan=UUID.randomUUID().toString(),cancelRequest=UUID.randomUUID().toString();
                    mvc.perform(post(testCases+"/plans").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+cancelledPlan+"\",\"title\":\"待取消计划\"}")).andExpect(status().isOk());
                    String planCancelBody="{\"requestId\":\""+cancelRequest+"\",\"expectedVersion\":1,\"reason\":\"计划重复\"}";
                    mvc.perform(post(testCases+"/plans/"+cancelledPlan+"/cancel").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(planCancelBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/plans/"+cancelledPlan+"/cancel").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(planCancelBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("CANCELLED"));
                    mvc.perform(post(testCases+"/plans/"+cancelledPlan+"/cancel").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(planCancelBody)).andExpect(status().isOk());
                    mvc.perform(get(testCases+"/plans/"+cancelledPlan+"/cancellation").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("计划重复"));
                    mvc.perform(get(testCases+"/plans/page").param("keyword","登录").param("status","DRAFT").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(planId));
                    mvc.perform(get(testCases+"/plans/page").param("keyword","不存在").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/plans/page").param("keyword","登录").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/plans/"+planId+"/cases").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"caseId\":\""+testId+"\",\"caseVersion\":1,\"expectedVersion\":1}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(get(testCases+"/plans/"+planId+"/cases").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].caseId").value(testId));
                    String reviewId=UUID.randomUUID().toString();
                    String reviewBody="{\"id\":\""+reviewId+"\",\"caseVersion\":1,\"reviewerIssuer\":\""+ISSUER+"\",\"reviewerSubject\":\"bob\"}";
                    mvc.perform(post(testCases+"/"+testId+"/reviews").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(reviewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("PENDING"));
                    mvc.perform(get("/api/v1/my/test-reviews").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].review.id").value(reviewId));
                    mvc.perform(get(testCases+"/reviews/mine/"+reviewId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    String reviewConclusion="{\"requestId\":\""+UUID.randomUUID()+"\",\"decision\":\"CHANGES_REQUESTED\",\"notes\":\"请补充异常步骤\"}";
                    mvc.perform(post(testCases+"/reviews/"+reviewId+"/conclusion").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(reviewConclusion)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("COMPLETED"));
                    mvc.perform(post(testCases+"/reviews/"+reviewId+"/conclusion").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(reviewConclusion)).andExpect(status().isOk());
                    mvc.perform(get(testCases+"/reviews/mine/"+reviewId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("COMPLETED"));
                    mvc.perform(get(testCases+"/reviews/mine/"+reviewId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    mvc.perform(get(testCases+"/"+testId+"/reviews/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].notes").value("请补充异常步骤"));
                    mvc.perform(get(testCases+"/"+testId+"/reviews/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/my/test-reviews").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String reviewOld=UUID.randomUUID().toString(), reviewNew=UUID.randomUUID().toString();
                    mvc.perform(post(testCases+"/"+testId+"/reviews").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(reviewBody.replace(reviewId,reviewOld))).andExpect(status().isOk());
                    String moveReviewBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"newReviewId\":\""+reviewNew+"\",\"reviewerIssuer\":\""+ISSUER+"\",\"reviewerSubject\":\"alice\",\"reason\":\"人员调整\"}";
                    mvc.perform(post(testCases+"/reviews/"+reviewOld+"/reassign").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(moveReviewBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/reviews/"+reviewOld+"/reassign").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(moveReviewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(reviewNew));
                    mvc.perform(get(testCases+"/"+testId+"/reviews/"+reviewOld+"/transitions").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("人员调整"));
                    String cancelReviewBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"计划调整\"}";
                    mvc.perform(post(testCases+"/reviews/"+reviewNew+"/cancel").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(cancelReviewBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("CANCELLED"));
                    String batchReview="{\"requestId\":\""+UUID.randomUUID()+"\",\"caseVersion\":1,\"reviewers\":[{\"issuer\":\""+ISSUER+"\",\"subject\":\"alice\"},{\"issuer\":\""+ISSUER+"\",\"subject\":\"bob\"}]}";
                    mvc.perform(post(testCases+"/"+testId+"/reviews/batch").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(batchReview)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/"+testId+"/reviews/batch").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(batchReview)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(post(testCases+"/"+testId+"/reviews/batch").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(batchReview)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    String duplicateReview="{\"id\":\""+UUID.randomUUID()+"\",\"caseVersion\":1,\"reviewerIssuer\":\""+ISSUER+"\",\"reviewerSubject\":\"bob\"}";
                    mvc.perform(post(testCases+"/"+testId+"/reviews").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(duplicateReview)).andExpect(status().isConflict());
                    mvc.perform(get("/api/v1/my/test-reviews").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    String testRun = testCases + "/" + testId + "/executions";
                    String testRunId=UUID.randomUUID().toString();
                    String testRunBody = "{\"id\":\"" + testRunId + "\",\"caseVersion\":1,\"result\":\"PASS\",\"notes\":\"实际验证通过\"}";
                    mvc.perform(post(testRun).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(testRunBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testRun).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(testRunBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.actorSubject").value("alice")).andExpect(jsonPath("$.result.id").value(testRunId)).andExpect(jsonPath("$.result.caseId").value(testId)).andExpect(jsonPath("$.result.caseVersion").value(1)).andExpect(jsonPath("$.result.result").value("PASS")).andExpect(jsonPath("$.result.notes").value("实际验证通过"));
                    mvc.perform(post(testRun).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(testRunBody)).andExpect(status().isOk());
                    mvc.perform(get(testRun).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(1));
                    mvc.perform(get(testRun + "/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    // Trace actual evidence back to the requirement version used by both test and task.
                    // A later requirement revision must not silently rewrite the historical links.
                    mvc.perform(get(requirements + "/" + requirementId + "/versions/page").param("limit", "1").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].version").value(3));
                    mvc.perform(get(path + "/" + childId + "/requirement-link").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementVersion").value(2));
                    mvc.perform(get(testCases + "/" + testId).header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.requirementId").value(requirementId))
                            .andExpect(jsonPath("$.result.requirementVersion").value(2));
                    mvc.perform(get(testRun + "/page").header("Authorization", "Bearer " + signedToken("bob")))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].caseId").value(testId))
                            .andExpect(jsonPath("$.result.items[0].caseVersion").value(1))
                            .andExpect(jsonPath("$.result.items[0].id").value(testRunId));
                    String testSummary=testCases+"/executions/summary";
                    String testProjectPage=testCases+"/executions/project-page";
                    mvc.perform(get(testProjectPage)).andExpect(status().isUnauthorized());
                    mvc.perform(get(testProjectPage).param("result","PASS").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(testRunId));
                    mvc.perform(get(testSummary)).andExpect(status().isUnauthorized());
                    mvc.perform(get(testSummary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.PASS").value(1));
                    mvc.perform(get(testSummary).param("from","2099-01-01").param("to","2099-01-31").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.PASS").doesNotExist());
                    mvc.perform(get(testProjectPage).param("from","2099-01-01").param("to","2099-01-31").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(testSummary).param("from","2099-02-01").param("to","2099-01-01").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get(testSummary).param("planId",planId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.PASS").doesNotExist());
                    mvc.perform(get(testProjectPage).param("planId",planId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/executions/summary").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"bob","VIEW");
                    mvc.perform(get(testSummary).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(testProjectPage).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"bob","VIEW");
                    String evidence="/api/v1/tenants/work-only/projects/p/test-execution-evidence",evidenceId=UUID.randomUUID().toString();
                    mvc.perform(multipart(evidence).file(sampleFile).param("id",evidenceId).param("caseId",testId).param("executionId",testRunId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(multipart(evidence).file(sampleFile).param("id",evidenceId).param("caseId",testId).param("executionId",testRunId).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(multipart(evidence).file(sampleFile).param("id",UUID.randomUUID().toString()).param("caseId",testId).param("executionId",UUID.randomUUID().toString()).header("Authorization","Bearer "+signedToken())).andExpect(status().isConflict());
                    mvc.perform(multipart(evidence).file(sampleFile).param("id",evidenceId).param("caseId",testId).param("executionId",testRunId).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(get(evidence).param("caseId",testId).param("executionId",testRunId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].filename").value("notes.txt")).andExpect(jsonPath("$.result.items[0].canDelete").value(false));
                    mvc.perform(get(evidence+"/"+evidenceId+"/download").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(content().bytes("hello".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-execution-evidence/"+evidenceId+"/download").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String evidenceDelete="{\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(post(evidence+"/"+evidenceId+"/delete").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(evidenceDelete)).andExpect(status().isForbidden());
                    mvc.perform(post(evidence+"/"+evidenceId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(evidenceDelete)).andExpect(status().isOk());
                    mvc.perform(post(evidence+"/"+evidenceId+"/delete").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(evidenceDelete)).andExpect(status().isOk());
                    String linkId=UUID.randomUUID().toString();String executionDefects=testRun+"/"+testRunId+"/defects",linkBody="{\"requestId\":\""+linkId+"\",\"defectId\":\""+defectId+"\"}";
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isForbidden());
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(linkBody.replace(defectId,itemId))).andExpect(status().isBadRequest());
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.defectId").value(defectId));
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(linkBody)).andExpect(status().isOk());
                    mvc.perform(get(executionDefects).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    String defectExecutions=path+"/"+defectId+"/test-executions";
                    mvc.perform(get(defectExecutions).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].executionId").value(testRunId)).andExpect(jsonPath("$.result.items[0].caseTitle").value("登录校验"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/"+defectId+"/test-executions").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(path+"/"+itemId+"/test-executions").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isBadRequest());
                    mvc.perform(get(testRun+"/"+testRunId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.result").value("PASS"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases/"+testId+"/executions/"+testRunId+"/defects").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String unlink=executionDefects+"/"+linkId+"/unlink",unlinkBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"误关联\"}";
                    mvc.perform(post(unlink).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(unlinkBody)).andExpect(status().isForbidden());
                    mvc.perform(post(unlink).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(unlinkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.reason").value("误关联"));
                    mvc.perform(post(unlink).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(unlinkBody)).andExpect(status().isOk());
                    mvc.perform(get(executionDefects).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(defectExecutions).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(executionDefects+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].revocation.reason").value("误关联"));
                    // The execution UI creates a defect and then links it with two stable identifiers.
                    String newDefect=UUID.randomUUID().toString(),createdDefectLink=UUID.randomUUID().toString();
                    String newDefectBody="{\"id\":\""+newDefect+"\",\"title\":\"执行中发现的问题\",\"type\":\"DEFECT\"}";
                    String newLinkBody="{\"requestId\":\""+createdDefectLink+"\",\"defectId\":\""+newDefect+"\"}";
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(newDefectBody)).andExpect(status().isForbidden());
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newDefectBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(newDefect)).andExpect(jsonPath("$.result.type").value("DEFECT"));
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newDefectBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(newDefect));
                    String initialDetail="{\"expectedVersion\":1,\"description\":\"\",\"reproduction\":\"打开登录页\",\"expected\":\"进入系统\",\"actual\":\"显示错误\"}";
                    mvc.perform(put(path+"/"+newDefect+"/details").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(initialDetail)).andExpect(status().isForbidden());
                    mvc.perform(put(path+"/"+newDefect+"/details").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(initialDetail)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(path+"/"+newDefect+"/details").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(initialDetail)).andExpect(status().isConflict());
                    mvc.perform(get(path+"/"+newDefect+"/details").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2)).andExpect(jsonPath("$.result.details.reproduction").value("打开登录页"));
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newLinkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.requestId").value(createdDefectLink)).andExpect(jsonPath("$.result.defectId").value(newDefect));
                    mvc.perform(post(executionDefects).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newLinkBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.requestId").value(createdDefectLink));
                    mvc.perform(get(executionDefects).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].defectId").value(newDefect));
                    mvc.perform(get(testRun+"/"+testRunId).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.result").value("PASS"));
                    String assignmentId = UUID.randomUUID().toString();
                    String assignmentBody = "{\"id\":\"" + assignmentId + "\",\"caseVersion\":1,\"assigneeIssuer\":\"" + ISSUER + "\",\"assigneeSubject\":\"bob\",\"dueDate\":\"2026-11-25\"}";
                    mvc.perform(post(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(assignmentBody)).andExpect(status().isBadRequest());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "EXECUTE_TESTS");
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/members/choices").param("purpose", "testing").param("query", "bob").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[0].subject").value("bob"));
                    mvc.perform(post(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(assignmentBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("PENDING"));
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].assignment.id").value(assignmentId));
                    mvc.perform(get(testCases + "/assignments/mine/" + assignmentId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(assignmentId));
                    var extraAssignments = new java.util.ArrayList<String>();
                    for (int n=0; n<101; n++) {
                        var extra=UUID.randomUUID().toString(); extraAssignments.add(extra);
                        jdbc.update("INSERT INTO test_assignments VALUES (?,?,?,?,?,?,?,NULL,'PENDING',NULL,UTC_TIMESTAMP(6))",extra,testId,1,ISSUER,"bob",ISSUER,"alice");
                    }
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(102)).andExpect(jsonPath("$.result.incomplete").value(false));
                    mvc.perform(get(testCases + "/assignments/mine/" + extraAssignments.getLast()).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk());
                    for (var extra:extraAssignments) jdbc.update("DELETE FROM test_assignments WHERE id=?",extra);

                    mvc.perform(get(testCases + "/assignments/mine/" + assignmentId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isForbidden());
                    mvc.perform(get(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].status").value("PENDING"));
                    mvc.perform(get(testCases + "/" + testId + "/assignments/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].status").value("PENDING"));
                    mvc.perform(get(testCases + "/" + testId + "/assignments/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String assignmentRun = testCases + "/assignments/" + assignmentId + "/execute";
                    String blockedExecutionId = UUID.randomUUID().toString();
                    String blockedRunBody = "{\"id\":\""+blockedExecutionId+"\",\"result\":\"BLOCKED\",\"notes\":\"环境等待恢复\"}";
                    mvc.perform(post(assignmentRun).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(blockedRunBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.blockReason").value("环境等待恢复")).andExpect(jsonPath("$.result.executionId").value(blockedExecutionId));
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].assignment.blockReason").value("环境等待恢复"));
                    String assignedExecutionId = UUID.randomUUID().toString();
                    String assignedRunBody = "{\"id\":\"" + assignedExecutionId + "\",\"result\":\"FAIL\",\"notes\":\"实际失败\"}";
                    mvc.perform(post(assignmentRun).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(assignedRunBody)).andExpect(status().isForbidden());
                    mvc.perform(post(assignmentRun).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(assignedRunBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("COMPLETED")).andExpect(jsonPath("$.result.id").value(assignmentId)).andExpect(jsonPath("$.result.caseId").value(testId)).andExpect(jsonPath("$.result.caseVersion").value(1));
                    mvc.perform(post(assignmentRun).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(assignedRunBody)).andExpect(status().isOk());
                    mvc.perform(post(assignmentRun).header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(blockedRunBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.executionId").value(assignedExecutionId)).andExpect(jsonPath("$.result.outcome").value("FAIL"));
                    mvc.perform(get(testRun+"/"+blockedExecutionId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(blockedExecutionId)).andExpect(jsonPath("$.result.caseId").value(testId)).andExpect(jsonPath("$.result.caseVersion").value(1)).andExpect(jsonPath("$.result.result").value("BLOCKED")).andExpect(jsonPath("$.result.notes").value("环境等待恢复"));
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(testCases + "/assignments/mine/" + assignmentId).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].status").value("COMPLETED"));
                    String handoverOld=UUID.randomUUID().toString(); String handoverNew=UUID.randomUUID().toString(); String handoverRequest=UUID.randomUUID().toString();
                    mvc.perform(post(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(assignmentBody.replace(assignmentId,handoverOld))).andExpect(status().isOk());
                    String handoverBody="{\"requestId\":\""+handoverRequest+"\",\"newAssignmentId\":\""+handoverNew+"\",\"assigneeIssuer\":\""+ISSUER+"\",\"assigneeSubject\":\"alice\",\"reason\":\"人员调整\"}";
                    mvc.perform(post(testCases + "/assignments/" + handoverOld + "/reassign").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(handoverBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases + "/assignments/" + handoverOld + "/reassign").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(handoverBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(handoverNew));
                    mvc.perform(post(testCases + "/assignments/" + handoverOld + "/reassign").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(handoverBody)).andExpect(status().isOk());
                    mvc.perform(get(testCases + "/" + testId + "/assignments/" + handoverOld + "/transitions").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].reason").value("人员调整"));
                    mvc.perform(get(testCases + "/" + testId + "/assignments/" + handoverOld + "/transitions").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String cancelBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"计划变化\"}";
                    mvc.perform(post(testCases + "/assignments/" + handoverNew + "/cancel").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(cancelBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("CANCELLED"));
                    String planDispatch="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":2,\"assigneeIssuer\":\""+ISSUER+"\",\"assigneeSubject\":\"bob\"}";
                    mvc.perform(post(testCases+"/plans/"+planId+"/dispatch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planDispatch)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("ACTIVE"));
                    mvc.perform(post(testCases+"/plans/"+planId+"/dispatch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(planDispatch)).andExpect(status().isOk());
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].assignment.planId").value(planId)).andExpect(jsonPath("$.result.items[0].assignment.planTitle").value("登录回归"));
                    mvc.perform(get(testCases+"/plans/"+planId+"/assignments/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    String linkedPlanAssignment=jdbc.queryForObject("SELECT assignment_id FROM test_plan_assignment_links WHERE plan_id=?",String.class,planId);
                    mvc.perform(get(testCases+"/plans/"+planId+"/assignments/"+linkedPlanAssignment).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(linkedPlanAssignment));
                    mvc.perform(get(testCases+"/plans/"+planId+"/assignments/"+linkedPlanAssignment).header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(testCases+"/plans/"+cancelledPlan+"/assignments/"+linkedPlanAssignment).header("Authorization", "Bearer " + signedToken())).andExpect(status().isConflict());
                    mvc.perform(get(testCases+"/plans/"+planId+"/execution-summary").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.pending").value(1));
                    mvc.perform(get(testCases+"/plans/"+planId+"/execution-summary").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.pending").value(1));
                    mvc.perform(get(testCases+"/plans/"+planId+"/assignments/page").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(linkedPlanAssignment));
                    String secondDispatch="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":3,\"assigneeIssuer\":\""+ISSUER+"\",\"assigneeSubject\":\"alice\"}";
                    mvc.perform(post(testCases+"/plans/"+planId+"/dispatch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(secondDispatch)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(4));
                    mvc.perform(get(testCases+"/plans/"+planId+"/assignments/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(2));
                    String closePlanBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":4}";
                    mvc.perform(post(testCases+"/plans/"+planId+"/close").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(closePlanBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/plans/"+planId+"/close").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(closePlanBody)).andExpect(status().isConflict());


                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
                    String revokedAssignment = UUID.randomUUID().toString();
                    mvc.perform(post(testCases + "/" + testId + "/assignments").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(assignmentBody.replace(assignmentId, revokedAssignment))).andExpect(status().isOk());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?", tenant.value(), "p", ISSUER, "bob", "EXECUTE_TESTS");
                    mvc.perform(get("/api/v1/my/test-assignments").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(get(testCases + "/assignments/mine").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());

                    String batchPlan=UUID.randomUUID().toString();
                    mvc.perform(post(testCases+"/plans").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+batchPlan+"\",\"title\":\"多人回归\"}")).andExpect(status().isOk());
                    mvc.perform(post(testCases+"/plans/"+batchPlan+"/cases").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"caseId\":\""+testId+"\",\"caseVersion\":1,\"expectedVersion\":1}")).andExpect(status().isOk());
                    String batchBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":2,\"assignees\":[{\"issuer\":\""+ISSUER+"\",\"subject\":\"alice\"},{\"issuer\":\""+ISSUER+"\",\"subject\":\"bob\"}]}";
                    mvc.perform(post(testCases+"/plans/"+batchPlan+"/dispatch-batch").header("Authorization", "Bearer " + signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isForbidden());
                    mvc.perform(post(testCases+"/plans/"+batchPlan+"/dispatch-batch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isBadRequest());
                    mvc.perform(get(testCases+"/plans/"+batchPlan).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("DRAFT"));
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "p", ISSUER, "bob", "EXECUTE_TESTS");
                    mvc.perform(post(testCases+"/plans/"+batchPlan+"/dispatch-batch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(4));
                    mvc.perform(post(testCases+"/plans/"+batchPlan+"/dispatch-batch").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON).content(batchBody)).andExpect(status().isOk());
                    mvc.perform(get(testCases+"/plans/"+batchPlan+"/assignments/page").header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(2));
                    String caseBatch=testCases+"/"+testId+"/assignments/batch",caseBatchBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"caseVersion\":1,\"assignees\":[{\"issuer\":\""+ISSUER+"\",\"subject\":\"alice\"},{\"issuer\":\""+ISSUER+"\",\"subject\":\"bob\"}]}";
                    mvc.perform(post(caseBatch).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(caseBatchBody)).andExpect(status().isForbidden());
                    mvc.perform(post(caseBatch).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(caseBatchBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(post(caseBatch).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(caseBatchBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    mvc.perform(post(caseBatch).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(caseBatchBody.replace("\"bob\"","\"alice\""))).andExpect(status().isBadRequest());
                    mvc.perform(post("/api/v1/tenants/work-only/projects/other/test-cases/"+testId+"/assignments/batch").header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(caseBatchBody)).andExpect(status().isForbidden());

                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/test-cases").header("Authorization", "Bearer " + signedToken("bob"))).andExpect(status().isForbidden());
                    String link = path + "/" + itemId + "/requirement-link";
                    var currentItem=mvc.perform(get(path+"/"+itemId).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    int linkVersion=com.jayway.jsonpath.JsonPath.read(currentItem,"$.result.version");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "other", ISSUER, "alice", "VIEW");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)", tenant.value(), "other", ISSUER, "alice", "EDIT_REQUIREMENT");
                    String foreignId = UUID.randomUUID().toString();
                    mvc.perform(post("/api/v1/tenants/work-only/projects/other/requirements").header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + foreignId + "\",\"title\":\"其他项目需求\",\"description\":\"内容\"}")).andExpect(status().isOk());
                    mvc.perform(put(link).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":"+linkVersion+",\"requirementId\":\"" + foreignId + "\",\"requirementVersion\":1}"))
                            .andExpect(status().isBadRequest());
                    mvc.perform(put(link).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":"+linkVersion+",\"requirementId\":\"" + requirementId + "\",\"requirementVersion\":2}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(linkVersion+1));
                    mvc.perform(get(link).header("Authorization", "Bearer " + signedToken())).andExpect(status().isOk())
                            .andExpect(jsonPath("$.result.link.requirementId").value(requirementId));
                    mvc.perform(delete(link).header("Authorization", "Bearer " + signedToken()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":"+(linkVersion+1)+"}"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(linkVersion+2));
                    mvc.perform(get(link + "/history").header("Authorization", "Bearer " + signedToken()))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2));
                    String importPath="/api/v1/tenants/work-only/projects/p/requirement-imports";
                    mvc.perform(get(importPath+"/template").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get(importPath+"/template").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    var excelRow=new com.yunect.devflow.requirement.internal.RequirementExcelTemplate.Row();excelRow.title="导入需求";excelRow.description="预览说明";var excelBytes=new java.io.ByteArrayOutputStream();new org.yunect.foundation.excel.ExcelCodec(org.yunect.foundation.excel.ExcelSecurityPolicy.defaults(),org.yunect.foundation.excel.importing.ImportUniqueKeyResolver.none()).writeXlsx(java.util.List.of(excelRow),com.yunect.devflow.requirement.internal.RequirementExcelTemplate.Row.class,excelBytes);
                    var excelFile=new org.springframework.mock.web.MockMultipartFile("file","requirements.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",excelBytes.toByteArray());
                    excelRow.title=" ";excelBytes.reset();new org.yunect.foundation.excel.ExcelCodec(org.yunect.foundation.excel.ExcelSecurityPolicy.defaults(),org.yunect.foundation.excel.importing.ImportUniqueKeyResolver.none()).writeXlsx(java.util.List.of(excelRow),com.yunect.devflow.requirement.internal.RequirementExcelTemplate.Row.class,excelBytes);var invalidExcel=new org.springframework.mock.web.MockMultipartFile("file","requirements.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",excelBytes.toByteArray());
                    mvc.perform(multipart(importPath).file(invalidExcel).header("Authorization","Bearer "+signedToken())).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.errors[0]").value("第 1 条：标题不能为空或超过 255 个字符。"));
                    mvc.perform(multipart(importPath).file(excelFile).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    var previewResponse=mvc.perform(multipart(importPath).file(excelFile).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].title").value("导入需求")).andReturn().getResponse().getContentAsString();
                    String batchId=com.jayway.jsonpath.JsonPath.read(previewResponse,"$.result.id"),confirmBody="{\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(get(importPath+"/"+batchId).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(importPath+"/"+batchId+"/confirm").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(confirmBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.state").value("COMMITTED"));
                    mvc.perform(post(importPath+"/"+batchId+"/confirm").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(confirmBody)).andExpect(status().isOk());
                    mvc.perform(post(importPath+"/"+batchId+"/cancel").header("Authorization","Bearer "+signedToken())).andExpect(status().isConflict());
                    var cancelResponse=mvc.perform(multipart(importPath).file(excelFile).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    String cancelBatch=com.jayway.jsonpath.JsonPath.read(cancelResponse,"$.result.id");
                    mvc.perform(post(importPath+"/"+cancelBatch+"/cancel").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(post(importPath+"/"+cancelBatch+"/cancel").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(post(importPath+"/"+cancelBatch+"/cancel").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk());
                    mvc.perform(get(importPath+"/"+cancelBatch).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.state").value("CANCELLED")).andExpect(jsonPath("$.result.items.length()").value(0));
                    mvc.perform(post(importPath+"/"+cancelBatch+"/confirm").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(confirmBody)).andExpect(status().isConflict());
                    String hierarchyChildId=UUID.randomUUID().toString();
                    mvc.perform(post(requirements).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+hierarchyChildId+"\",\"title\":\"子需求\",\"description\":\"\"}")).andExpect(status().isOk());
                    String hierarchy=requirements+"/"+hierarchyChildId+"/parent", hierarchyBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedRequirementRevision\":1,\"expectedLinkRevision\":0,\"parentId\":\""+requirementId+"\"}";
                    mvc.perform(put(hierarchy).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(hierarchyBody)).andExpect(status().isForbidden());
                    mvc.perform(put(hierarchy).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(hierarchyBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.parentId").value(requirementId));
                    mvc.perform(put(hierarchy).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(hierarchyBody)).andExpect(status().isOk());
                    mvc.perform(get(hierarchy+"/detail").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(requirementId));
                    mvc.perform(get(requirements+"/"+requirementId+"/children").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(hierarchyChildId));
                    mvc.perform(get(hierarchy+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].parentTitle").isNotEmpty());
                    String nestedId=UUID.randomUUID().toString();String createChildBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"childId\":\""+nestedId+"\",\"expectedParentRevision\":1,\"title\":\"细分需求\",\"description\":\"手工录入\"}";String childrenPath=requirements+"/"+hierarchyChildId+"/children";
                    mvc.perform(post(childrenPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(createChildBody)).andExpect(status().isForbidden());
                    mvc.perform(post(childrenPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(createChildBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.id").value(nestedId));
                    mvc.perform(post(childrenPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(createChildBody)).andExpect(status().isOk());
                    mvc.perform(get(childrenPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id").value(nestedId));
                    mvc.perform(get(requirements+"/tree/roots").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id",org.hamcrest.Matchers.hasItem(requirementId))).andExpect(jsonPath("$.result.items[*].id",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(hierarchyChildId))));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/tree/roots").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String subWorkId=UUID.randomUUID().toString();mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+subWorkId+"\",\"title\":\"子任务\"}")).andExpect(status().isOk());
                    String workParent=path+"/"+subWorkId+"/parent",workParentBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedItemRevision\":1,\"expectedLinkRevision\":0,\"parentId\":\""+itemId+"\"}";
                    mvc.perform(put(workParent).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(workParentBody)).andExpect(status().isForbidden());
                    mvc.perform(put(workParent).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(workParentBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.parentId").value(itemId));
                    mvc.perform(put(workParent).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(workParentBody)).andExpect(status().isOk());
                    mvc.perform(get(workParent+"/detail").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.id.value").value(itemId));
                    mvc.perform(get(path+"/"+itemId+"/children").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(subWorkId));
                    mvc.perform(get(workParent+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].parentTitle").isNotEmpty());
                    String subDefectId=UUID.randomUUID().toString(),createSubWork="{\"requestId\":\""+UUID.randomUUID()+"\",\"childId\":\""+subDefectId+"\",\"expectedParentRevision\":1,\"title\":\"子缺陷\",\"type\":\"DEFECT\"}",subWorkPath=path+"/"+subWorkId+"/children";
                    mvc.perform(post(subWorkPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(createSubWork)).andExpect(status().isForbidden());
                    mvc.perform(post(subWorkPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(createSubWork)).andExpect(status().isOk()).andExpect(jsonPath("$.result.type").value("DEFECT"));
                    mvc.perform(post(subWorkPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(createSubWork)).andExpect(status().isOk());
                    mvc.perform(get(subWorkPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].id.value").value(subDefectId));
                    mvc.perform(get(path+"/tree/roots").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].id.value",org.hamcrest.Matchers.hasItem(itemId))).andExpect(jsonPath("$.result.items[*].id.value",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(subWorkId))));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/tree/roots").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String criteriaPath=requirements+"/"+nestedId+"/acceptance-criteria",criteriaBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":1,\"criteria\":\"客户可以登录\"}";
                    mvc.perform(get(criteriaPath+"/1").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.criteria").value(""));
                    mvc.perform(put(criteriaPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(criteriaBody)).andExpect(status().isForbidden());
                    mvc.perform(put(criteriaPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(criteriaBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(put(criteriaPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(criteriaBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(get(criteriaPath+"/2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.criteria").value("客户可以登录"));
                    mvc.perform(get(criteriaPath+"/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].criteria").value("客户可以登录"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+nestedId+"/acceptance-criteria/history").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/requirements/"+nestedId+"/acceptance-criteria/2").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());
                    String returnItem=UUID.randomUUID().toString(),returnPath=path+"/"+returnItem+"/returns",returnBody="{\"expectedVersion\":2,\"recipientIssuer\":\""+ISSUER+"\",\"recipientSubject\":\"alice\",\"reason\":\"需要调整范围\",\"expectation\":\"确认交付范围\",\"expectedResponseBy\":\"2026-12-05\",\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+returnItem+"\",\"title\":\"退回任务\"}")).andExpect(status().isOk());
                    mvc.perform(put(path+"/"+returnItem+"/assignee").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\""+ISSUER+"\",\"subject\":\"bob\"}")).andExpect(status().isOk());
                    mvc.perform(get(returnPath+"/availability").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.canReturn").value(true));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/members/choices").param("purpose","work-item-return").param("query","alice").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.hasItem("alice")));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/p/members/choices").param("purpose","work-item-return").param("query","bob").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.members[*].subject",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("bob"))));
                    mvc.perform(post(returnPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(returnBody)).andExpect(status().isForbidden());
                    mvc.perform(post(returnPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(returnBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(post(returnPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(returnBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(get(returnPath).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].reason").value("需要调整范围")).andExpect(jsonPath("$.result.items[0].expectation").value("确认交付范围")).andExpect(jsonPath("$.result.items[0].expectedResponseBy").value("2026-12-05"));
                    mvc.perform(get(returnPath+"/availability").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.currentReturn.reason").value("需要调整范围")).andExpect(jsonPath("$.result.currentReturn.expectation").value("确认交付范围")).andExpect(jsonPath("$.result.currentReturn.expectedResponseBy").value("2026-12-05"));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[*].item.id.value",org.hamcrest.Matchers.hasItem(returnItem))).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+returnItem+"')].handoffExpectedBy",org.hamcrest.Matchers.hasItem("2026-12-05"))).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+returnItem+"')].handoffKind",org.hamcrest.Matchers.hasItem("RETURN"))).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+returnItem+"')].handoffAvailable",org.hamcrest.Matchers.hasItem(true)));
                    mvc.perform(get(path+"/"+returnItem).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("TODO")).andExpect(jsonPath("$.result.assigneeSubject").value("alice"));
                    String transferItem=UUID.randomUUID().toString(),transferPath=path+"/"+transferItem+"/returns",transferBody="{\"expectedVersion\":2,\"recipientIssuer\":\""+ISSUER+"\",\"recipientSubject\":\"alice\",\"reason\":\"请继续跟进\",\"kind\":\"TRANSFER\",\"requestId\":\""+UUID.randomUUID()+"\"}";
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+transferItem+"\",\"title\":\"转交任务\"}")).andExpect(status().isOk());
                    mvc.perform(put(path+"/"+transferItem+"/assignee").header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\""+ISSUER+"\",\"subject\":\"bob\"}")).andExpect(status().isOk());
                    mvc.perform(post(transferPath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(transferBody)).andExpect(status().isOk());
                    mvc.perform(get(transferPath+"/availability").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.currentReturn.kind").value("TRANSFER"));
                    mvc.perform(get("/api/v1/my/work-items").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+transferItem+"')].handoffKind",org.hamcrest.Matchers.hasItem("TRANSFER")));
                    String trackedRequirement=UUID.randomUUID().toString(),trackedItem=UUID.randomUUID().toString(),trackedLink=path+"/"+trackedItem+"/requirement-link";
                    mvc.perform(post(requirements).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+trackedRequirement+"\",\"title\":\"需求原版\",\"description\":\"原范围\"}")).andExpect(status().isOk());
                    mvc.perform(put(requirements+"/"+trackedRequirement).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"title\":\"需求新版\",\"description\":\"更新范围\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
                    mvc.perform(post(path).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+trackedItem+"\",\"title\":\"需求关联任务\"}")).andExpect(status().isOk());
                    String oldLink="{\"expectedVersion\":1,\"requirementId\":\""+trackedRequirement+"\",\"requirementVersion\":1}",newLink="{\"expectedVersion\":2,\"requirementId\":\""+trackedRequirement+"\",\"requirementVersion\":2}";
                    mvc.perform(put(trackedLink).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(oldLink)).andExpect(status().isOk());
                    mvc.perform(put(trackedLink).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(newLink)).andExpect(status().isForbidden());
                    mvc.perform(put(trackedLink).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newLink)).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(3));
                    mvc.perform(put(trackedLink).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(newLink)).andExpect(status().isConflict());
                    mvc.perform(get(trackedLink).header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.link.requirementVersion").value(2));
                    mvc.perform(get(trackedLink+"/history").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(2)).andExpect(jsonPath("$.result[1].oldRequirementVersion").value(1)).andExpect(jsonPath("$.result[1].newRequirementVersion").value(2));

                    String standaloneId=UUID.randomUUID().toString(),standalonePath=path+"/with-initial-plan";
                    String standaloneBody="{\"id\":\""+standaloneId+"\",\"title\":\"带计划任务\",\"type\":\"TASK\",\"assigneeIssuer\":\""+ISSUER+"\",\"assigneeSubject\":\"bob\",\"startDate\":\"2026-12-01\",\"dueDate\":\"2026-12-04\",\"priority\":\"URGENT\"}";
                    mvc.perform(post(standalonePath).contentType(MediaType.APPLICATION_JSON).content(standaloneBody)).andExpect(status().isUnauthorized());
                    mvc.perform(post(standalonePath).header("Authorization","Bearer "+signedToken("bob")).contentType(MediaType.APPLICATION_JSON).content(standaloneBody)).andExpect(status().isForbidden());
                    mvc.perform(post(standalonePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(standaloneBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value("bob"));
                    mvc.perform(post(standalonePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(standaloneBody)).andExpect(status().isOk());
                    mvc.perform(post(standalonePath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(standaloneBody.replace("2026-12-04","2026-12-05"))).andExpect(status().isConflict());
                    mvc.perform(get(path+"/"+standaloneId+"/plan").header("Authorization","Bearer "+signedToken())).andExpect(status().isOk()).andExpect(jsonPath("$.result.plan.dueDate").value("2026-12-04")).andExpect(jsonPath("$.result.plan.priority").value("URGENT"));

                    jdbc.update("UPDATE work_items SET status='broken' WHERE tenant_id=? AND project_id=? AND id=?",tenant.value(),"p",standaloneId);
                    long repairVersion=jdbc.queryForObject("SELECT version FROM work_items WHERE tenant_id=? AND project_id=? AND id=?",Long.class,tenant.value(),"p",standaloneId);
                    String repairPath=path+"/"+standaloneId+"/status-repairs",repairBody="{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":"+repairVersion+",\"expectedRawStatus\":\"broken\",\"status\":\"TODO\",\"reason\":\"核对原记录\"}";
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),"p",ISSUER,"alice","MANAGE_PROJECT");
                    mvc.perform(post(repairPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(repairBody)).andExpect(status().isForbidden());
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"p",ISSUER,"alice","MANAGE_PROJECT");
                    mvc.perform(post(repairPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(repairBody)).andExpect(status().isOk()).andExpect(jsonPath("$.result.oldStatus").value("broken"));
                    mvc.perform(post(repairPath).header("Authorization","Bearer "+signedToken()).contentType(MediaType.APPLICATION_JSON).content(repairBody)).andExpect(status().isOk());
                    mvc.perform(get(repairPath).header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].reason").value("核对原记录"));
                    mvc.perform(get("/api/v1/tenants/work-only/projects/other/work-items/"+standaloneId+"/status-repairs").header("Authorization","Bearer "+signedToken("bob"))).andExpect(status().isForbidden());

                    // Exercise the personal portfolio cursor through HTTP and real MySQL, including assignment and access changes.
                    String bulkProject="portfolio-bulk", portfolioPath="/api/v1/my/work-items", bobToken=signedToken("bob");
                    jdbc.update("INSERT INTO project_catalog VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),bulkProject,"分页项目",ISSUER,"alice");
                    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),bulkProject,ISSUER,"bob","VIEW");
                    Set<String> expectedIds=new HashSet<>();
                    for(int n=0;n<205;n++){
                        String id=UUID.randomUUID().toString();expectedIds.add(id);
                        jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,created_at,assignee_issuer,assignee_subject) VALUES (?,?,?,?,?,?,?,TIMESTAMPADD(SECOND,?,'2026-01-01 00:00:00'),?,?)",id,tenant.value(),bulkProject,"分页任务 "+n,"分页任务 "+n,ISSUER,"alice",n,ISSUER,"bob");
                    }
                    jdbc.update("INSERT INTO work_items (id,tenant_id,project_id,title,original_title,creator_issuer,creator_subject,created_at,assignee_issuer,assignee_subject) VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?,?)",UUID.randomUUID().toString(),tenant.value(),bulkProject,"其他人任务","其他人任务",ISSUER,"alice",ISSUER,"alice");
                    var portfolioMapper=new com.fasterxml.jackson.databind.ObjectMapper();var actualIds=new HashSet<String>();String cursor=null,firstCursor=null;
                    for(int pageIndex=0;pageIndex<3;pageIndex++){
                        var request=get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).header("Authorization","Bearer "+bobToken);
                        if(cursor!=null)request.param("before",cursor);
                        var body=portfolioMapper.readTree(mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.result.incomplete").value(false)).andReturn().getResponse().getContentAsString()).path("result");
                        assertThat(body.path("items").size()).isEqualTo(pageIndex<2?100:5);
                        for(var row:body.path("items"))assertThat(actualIds.add(row.path("item").path("id").path("value").asText())).isTrue();
                        cursor=body.path("nextCursor").isNull()?null:body.path("nextCursor").asText();
                        if(pageIndex==0)firstCursor=cursor;
                        if(pageIndex<2)assertThat(cursor).isNotBlank();else assertThat(cursor).isNull();
                    }
                    assertThat(actualIds).isEqualTo(expectedIds);
                    mvc.perform(get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).param("keyword","分页任务 0").header("Authorization","Bearer "+bobToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1)).andExpect(jsonPath("$.result.items[0].item.title").value("分页任务 0"));
                    mvc.perform(get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).param("keyword","其他人任务").header("Authorization","Bearer "+bobToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(0));
                    String someId=expectedIds.iterator().next();var number=jdbc.queryForObject("SELECT public_number FROM work_items WHERE tenant_id=? AND project_id=? AND id=?",Long.class,tenant.value(),bulkProject,someId);
                    mvc.perform(get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).param("keyword","TASK-"+number).header("Authorization","Bearer "+bobToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[?(@.item.id.value == '"+someId+"')].item.title",org.hamcrest.Matchers.not(org.hamcrest.Matchers.empty())));
                    mvc.perform(get(portfolioPath).param("keyword","任务").header("Authorization","Bearer "+bobToken)).andExpect(status().isBadRequest());
                    jdbc.update("UPDATE work_items SET assignee_subject='alice' WHERE tenant_id=? AND project_id=? AND id=?",tenant.value(),bulkProject,firstCursor);
                    mvc.perform(get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).param("before",firstCursor).header("Authorization","Bearer "+bobToken)).andExpect(status().isBadRequest());
                    jdbc.update("DELETE FROM project_grants WHERE tenant_id=? AND project_id=? AND issuer=? AND subject_id=? AND action=?",tenant.value(),bulkProject,ISSUER,"bob","VIEW");
                    mvc.perform(get(portfolioPath).param("tenant",tenant.value()).param("project",bulkProject).param("before",firstCursor).header("Authorization","Bearer "+bobToken)).andExpect(status().isForbidden());


                });
    }
    private static String signedToken(String subject) throws Exception {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(subject).issuer(ISSUER).audience("devflow").claim("client_id", "client")
                .jwtID(UUID.randomUUID().toString()).issueTime(Date.from(now.minusSeconds(1))).expirationTime(Date.from(now.plusSeconds(120))).build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID(key.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
