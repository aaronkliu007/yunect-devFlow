package com.yunect.devflow.app;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.yunect.foundation.oidc.TrustedOidcTransport;

/** 产品对产品的可选连接；凭据从部署环境注入。 */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="devflow.msgflow.open-api",name="enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(MsgFlowConfiguredCondition.class)
class MsgFlowDiscussionConfiguration {
    @Bean(destroyMethod="close") MsgFlowNetwork msgFlowNetwork(Environment environment){
        var origin=URI.create(environment.getRequiredProperty("devflow.msgflow.open-api.origin"));
        String configured=environment.getProperty("devflow.msgflow.open-api.networks","");
        List<String> networks=configured.isBlank()?List.of():Arrays.stream(configured.split(",",-1)).map(String::strip).toList();
        return new MsgFlowNetwork(new TrustedOidcTransport(Map.of(origin,networks),Map.of()));
    }
    @Bean MsgFlowDiscussionClient msgFlowDiscussionClient(Environment environment,MsgFlowNetwork network){
        return new MsgFlowDiscussionClient(URI.create(environment.getRequiredProperty("devflow.msgflow.open-api.origin")),environment.getRequiredProperty("devflow.msgflow.open-api.key"),network.transport,environment.getProperty("devflow.msgflow.public-origin",""));
    }
    static final class MsgFlowNetwork implements AutoCloseable {
        final TrustedOidcTransport transport;MsgFlowNetwork(TrustedOidcTransport transport){this.transport=transport;}
        @Override public void close() throws IOException {transport.close();}
    }
}
