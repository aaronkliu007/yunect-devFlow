package com.yunect.devflow.app;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import org.yunect.foundation.oidc.TrustedOidcTransport;

/** 通过 msgFlow Open API 获取员工明确交接的讨论，不访问其数据库。 */
final class MsgFlowDiscussionClient {
    private final URI origin;private final String key;private final TrustedOidcTransport transport;private final String publicOrigin;
    MsgFlowDiscussionClient(URI origin,String key,TrustedOidcTransport transport){
        this(origin,key,transport,"");
    }
    MsgFlowDiscussionClient(URI origin,String key,TrustedOidcTransport transport,String publicOrigin){
        if(origin==null||!"https".equalsIgnoreCase(origin.getScheme())||origin.getHost()==null||origin.getRawUserInfo()!=null||origin.getRawQuery()!=null||origin.getRawFragment()!=null||!(origin.getRawPath()==null||origin.getRawPath().isEmpty())||origin.getPort()==0||origin.getPort()>65535)throw new IllegalArgumentException("Invalid msgFlow origin");
        if(key==null||key.isBlank()||key.length()>512||key.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid msgFlow API key");
        this.origin=origin;this.key=key;this.transport=Objects.requireNonNull(transport);this.publicOrigin=validatePublicOrigin(publicOrigin);
    }
    private static String validatePublicOrigin(String value){
        if(value==null||value.isBlank())return null;
        if(value.length()>2048||value.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid public msgFlow origin");
        var uri=URI.create(value);if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||uri.getRawQuery()!=null||uri.getRawFragment()!=null||!(uri.getRawPath()==null||uri.getRawPath().isEmpty()||uri.getRawPath().equals("/"))||uri.getPort()==0||uri.getPort()>65535)throw new IllegalArgumentException("Invalid public msgFlow origin");
        return uri.getScheme()+"://"+uri.getRawAuthority();
    }
    Optional<Draft> read(UUID id,String secret){
        if(id==null||id.version()!=4||id.variant()!=2||secret==null||!secret.matches("grant1-[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"))throw new IllegalArgumentException("Invalid discussion grant");
        var uri=UriComponentsBuilder.fromUri(origin).pathSegment("open-api","v1","discussion-grants","read").build().encode().toUri();
        var headers=new HttpHeaders();headers.setContentType(MediaType.APPLICATION_JSON);headers.set("X-API-Key",key);
        try {
            var response=transport.restTemplate().exchange(uri,HttpMethod.POST,new HttpEntity<>(new Input(id,secret),headers),Draft.class);var draft=response.getBody();
            if(!response.getStatusCode().is2xxSuccessful()||draft==null||draft.source()==null||!valid(draft.source().conversationId())||draft.source().messageIds()==null||draft.source().messageIds().isEmpty()||draft.source().messageIds().size()>20
                ||draft.source().messageIds().stream().anyMatch(v->!valid(v))||new HashSet<>(draft.source().messageIds()).size()!=draft.source().messageIds().size()
                ||draft.previews()==null||draft.previews().size()!=draft.source().messageIds().size()||draft.previews().stream().anyMatch(Objects::isNull)
                ||draft.editableText()==null||draft.editableText().length()>16384||draft.editableText().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65532)throw new IllegalStateException("Invalid msgFlow discussion response");
            return Optional.of(new Draft(new Source(draft.source().conversationId(),List.copyOf(draft.source().messageIds())),List.copyOf(draft.previews()),draft.editableText()));
        }catch(HttpClientErrorException denied){if(denied.getStatusCode().value()==401||denied.getStatusCode().value()==403||denied.getStatusCode().value()==404)return Optional.empty();throw new IllegalStateException("msgFlow discussion unavailable");}
        catch(RestClientException unavailable){throw new IllegalStateException("msgFlow discussion unavailable");}
    }
    boolean complete(UUID grant,String secret,String tenant,String project,UUID workItemId) {
        return sendCompletion("complete",grant,secret,tenant,project,workItemId);
    }
    boolean publish(UUID grant,String secret,String tenant,String project,UUID workItemId) {
        return sendCompletion("publish",grant,secret,tenant,project,workItemId);
    }
    private boolean sendCompletion(String action,UUID grant,String secret,String tenant,String project,UUID workItemId) {
        if(grant==null||grant.version()!=4||grant.variant()!=2||secret==null||!secret.matches("grant1-[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")||!valid(tenant)||!valid(project)||workItemId==null)throw new IllegalArgumentException("Invalid discussion completion");
        try {var response=transport.restTemplate().exchange(endpoint("discussion-grants",action),HttpMethod.POST,new HttpEntity<>(new Complete(grant,secret,tenant,project,workItemId),headers()),Void.class);
            if(response.getStatusCode().value()!=204)throw new IllegalStateException("Invalid msgFlow completion response");return true;
        }catch(HttpClientErrorException denied){if(denied.getStatusCode().value()==401||denied.getStatusCode().value()==403||denied.getStatusCode().value()==404)return false;if(denied.getStatusCode().value()==409)throw new com.yunect.devflow.workitem.api.WorkItemOperationConflictException();throw new IllegalStateException("msgFlow completion unavailable");}
        catch(RestClientException unavailable){throw new IllegalStateException("msgFlow completion unavailable");}
    }
    Optional<Source> source(String tenant,String project,UUID workItemId){
        if(!valid(tenant)||!valid(project)||workItemId==null)throw new IllegalArgumentException("Invalid work item");
        try{var response=transport.restTemplate().exchange(endpoint("work-item-discussion-source"),HttpMethod.POST,new HttpEntity<>(new Query(tenant,project,workItemId),headers()),Source.class);var source=response.getBody();
            if(!response.getStatusCode().is2xxSuccessful()||source==null||!valid(source.conversationId())||source.messageIds()==null||source.messageIds().isEmpty()||source.messageIds().size()>20||source.messageIds().stream().anyMatch(v->!valid(v))||new HashSet<>(source.messageIds()).size()!=source.messageIds().size())throw new IllegalStateException("Invalid msgFlow source response");
            return Optional.of(new Source(source.conversationId(),List.copyOf(source.messageIds()),publicOrigin));
        }catch(HttpClientErrorException denied){if(denied.getStatusCode().value()==401||denied.getStatusCode().value()==403||denied.getStatusCode().value()==404)return Optional.empty();throw new IllegalStateException("msgFlow source unavailable");}
        catch(RestClientException unavailable){throw new IllegalStateException("msgFlow source unavailable");}
    }
    private URI endpoint(String... parts){var builder=UriComponentsBuilder.fromUri(origin).pathSegment("open-api","v1");for(String part:parts)builder.pathSegment(part);return builder.build().encode().toUri();}
    private HttpHeaders headers(){var headers=new HttpHeaders();headers.setContentType(MediaType.APPLICATION_JSON);headers.set("X-API-Key",key);return headers;}
    record Complete(UUID id,String secret,String tenantId,String projectId,UUID workItemId){@Override public String toString(){return "Complete[redacted]";}}
    record Query(String tenantId,String projectId,UUID workItemId) { }
    private static boolean valid(String value){return value!=null&&!value.isBlank()&&value.length()<=128&&value.chars().noneMatch(Character::isISOControl);}
    record Input(UUID id,String secret){@Override public String toString(){return "Input[redacted]";}}
    record Source(String conversationId,List<String> messageIds,String publicOrigin) { Source(String conversationId,List<String> messageIds){this(conversationId,messageIds,null);} }
    record Draft(Source source,List<String> previews,String editableText) { }
}
