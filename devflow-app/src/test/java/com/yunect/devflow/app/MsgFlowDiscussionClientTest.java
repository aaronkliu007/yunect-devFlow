package com.yunect.devflow.app;

import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.yunect.foundation.oidc.TrustedOidcTransport;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class MsgFlowDiscussionClientTest {
    @Test void includesOnlyConfiguredSafePublicOriginInAuthorizedSource() {
        var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);
        var client=new MsgFlowDiscussionClient(URI.create("https://internal.test"),"test-api-key",transport,"https://chat.example.test");
        server.expect(requestTo("https://internal.test/open-api/v1/work-item-discussion-source")).andRespond(withSuccess("{\"conversationId\":\"room\",\"messageIds\":[\"one\"]}",MediaType.APPLICATION_JSON));
        assertEquals("https://chat.example.test",client.source("tenant","project",UUID.randomUUID()).orElseThrow().publicOrigin());server.verify();
        for(String invalid:java.util.List.of("https://chat.example.test/path","https://user@chat.example.test","https://chat.example.test/?token=x","http://chat.example.test","javascript:alert(1)"))
            assertThrows(IllegalArgumentException.class,()->new MsgFlowDiscussionClient(URI.create("https://internal.test"),"test-api-key",transport,invalid));
    }
    @Test void sendsPublicationWithTheProductApiKeyAndGrant() {
        var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);
        var client=new MsgFlowDiscussionClient(URI.create("https://msgflow.test"),"test-api-key",transport);var grant=UUID.randomUUID();var item=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();
        server.expect(requestTo("https://msgflow.test/open-api/v1/discussion-grants/publish")).andExpect(header("X-API-Key","test-api-key"))
            .andExpect(content().json("{\"id\":\""+grant+"\",\"secret\":\""+secret+"\",\"tenantId\":\"tenant\",\"projectId\":\"project\",\"workItemId\":\""+item+"\"}"))
            .andRespond(withStatus(HttpStatus.NO_CONTENT));
        assertTrue(client.publish(grant,secret,"tenant","project",item));server.verify();
    }
    @Test void reportsAnExistingDifferentDiscussionAsAConflict() {
        var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);
        var client=new MsgFlowDiscussionClient(URI.create("https://msgflow.test"),"test-api-key",transport);
        server.expect(requestTo("https://msgflow.test/open-api/v1/discussion-grants/complete")).andRespond(withStatus(HttpStatus.CONFLICT));
        assertThrows(com.yunect.devflow.workitem.api.WorkItemOperationConflictException.class,()->client.complete(UUID.randomUUID(),"grant1-"+UUID.randomUUID(),"tenant","project",UUID.randomUUID()));server.verify();
    }
    @Test void productKeyReadsOnlyExplicitGrantAndNeverLeaksCredentials() {
        var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);
        var client=new MsgFlowDiscussionClient(URI.create("https://msgflow.test"),"key-not-for-output",transport);
        var id=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();String url="https://msgflow.test/open-api/v1/discussion-grants/read";
        server.expect(requestTo(url)).andExpect(header("X-API-Key","key-not-for-output"))
            .andExpect(content().json("{\"id\":\""+id+"\",\"secret\":\""+secret+"\"}"))
            .andRespond(withSuccess("{\"source\":{\"conversationId\":\"room\",\"messageIds\":[\"one\"]},\"previews\":[\"hello\"],\"editableText\":\"edited content\"}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(url)).andRespond(withServerError());
        var draft=client.read(id,secret).orElseThrow();assertEquals("edited content",draft.editableText());assertEquals("room",draft.source().conversationId());
        assertTrue(client.read(id,secret).isEmpty());var unavailable=assertThrows(IllegalStateException.class,()->client.read(id,secret));
        assertFalse(unavailable.toString().contains("key-not-for-output"));assertFalse(unavailable.toString().contains(secret));server.verify();
    }
    @Test void recordsAndResolvesOnlyTheExternalWorkItemReference() {
        var rest=new RestTemplate();var server=MockRestServiceServer.bindTo(rest).build();var transport=mock(TrustedOidcTransport.class);when(transport.restTemplate()).thenReturn(rest);
        var client=new MsgFlowDiscussionClient(URI.create("https://msgflow.test"),"test-api-key",transport);var grant=UUID.randomUUID();var item=UUID.randomUUID();String secret="grant1-"+UUID.randomUUID();
        server.expect(requestTo("https://msgflow.test/open-api/v1/discussion-grants/complete")).andExpect(header("X-API-Key","test-api-key"))
            .andRespond(withStatus(HttpStatus.NO_CONTENT));
        server.expect(requestTo("https://msgflow.test/open-api/v1/work-item-discussion-source")).andExpect(header("X-API-Key","test-api-key"))
            .andRespond(withSuccess("{\"conversationId\":\"room\",\"messageIds\":[\"one\"]}",MediaType.APPLICATION_JSON));
        assertTrue(client.complete(grant,secret,"dev-tenant","project",item));
        assertEquals("room",client.source("dev-tenant","project",item).orElseThrow().conversationId());server.verify();
    }
}
