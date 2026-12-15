package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.workitem.api.DiscussionDrafts;
import com.yunect.devflow.workitem.internal.JdbcDiscussionDrafts;
import com.yunect.devflow.workitem.api.DiscussionDraftCompletion;
import com.yunect.devflow.workitem.internal.JdbcDiscussionDraftCompletion;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import java.net.URI;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.yunect.foundation.oidc.OidcLiveIntrospection;
import org.yunect.foundation.oidc.TrustedOidcTransport;

/** Explicit opt-in; schema deployment remains separate from application startup. */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="devflow.discussion-draft",name="enabled",havingValue="true")
class DiscussionDraftConfiguration {
    @Bean DraftLiveVerifier draftLiveVerifier(@Qualifier("foundationOidcJwtDecoder") JwtDecoder local,TrustedOidcTransport transport,Environment env) {
        if(!"resource-server".equals(env.getProperty("yun.oidc.mode"))||!"database".equals(env.getProperty("devflow.authorization.mode"))
            ||!env.getProperty("devflow.work-item.api.enabled",Boolean.class,false)||!env.getProperty("devflow.modules.work-item.enabled",Boolean.class,true))
            throw new IllegalStateException("Discussion draft requires the work-item API and database authorization");
        return new DraftLiveVerifier(OidcLiveIntrospection.decoder(local,URI.create(env.getRequiredProperty("devflow.identity.introspection-uri")),
            env.getRequiredProperty("devflow.identity.introspection-client-id"),env.getRequiredProperty("devflow.identity.introspection-client-secret"),transport.restTemplate()));
    }
    @Bean DiscussionDrafts discussionDrafts(DataSource dataSource,ProjectAccessPort access) {return new JdbcDiscussionDrafts(dataSource,access,Clock.systemUTC());}
    @Bean DiscussionDraftCompletion discussionDraftCompletion(DataSource dataSource,ProjectAccessPort access,DiscussionDrafts drafts,JdbcWorkItemService workItems) {
        return new JdbcDiscussionDraftCompletion(dataSource,access,drafts,workItems,workItems,workItems);
    }
}
