package com.yunect.devflow.app;

import com.yunect.devflow.security.local.*;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Local bearer sessions are verified by DevFlow and do not contact an identity server. */
@Configuration(proxyBeanMethods=false)
@EnableWebSecurity
@ConditionalOnProperty(name="devflow.local-auth.enabled",havingValue="true")
public class LocalSecurityConfiguration {
    static final String LOCAL_ISSUER="https://devflow.local.invalid";

    @Bean @ConditionalOnMissingBean(LocalAccountStore.class)
    LocalAccountStore localAccounts(DataSource source, Environment environment) {
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared")))
            ControlSchemaReadiness.verify(source, "classpath:db/migration/local_auth", "flyway_local_auth_schema_history");
        else LocalAccountSchema.migrate(source);
        return new LocalAccountStore(source,new Pbkdf2PasswordHasher());
    }

    @Bean @ConditionalOnMissingBean(LocalSessionService.class)
    LocalSessionService localSessions(DataSource source,LocalAccountStore accounts) {
        return new LocalSessionService(source,accounts,Duration.ofHours(8),new LocalLoginThrottle(source,10,60,Duration.ofMinutes(10)));
    }

    @Bean @ConditionalOnMissingBean(LocalApiKeyService.class)
    LocalApiKeyService localApiKeys(DataSource source) { return new LocalApiKeyService(source); }

    @Bean SecurityFilterChain localSecurityFilterChain(HttpSecurity http,LocalSessionService sessions,LocalApiKeyService keys,Environment environment,ObjectProvider<JwtDecoder> decoders) throws Exception {
        String mode=environment.getProperty("yun.oidc.mode","off");
        if (!"off".equals(mode) && !("resource-server".equals(mode) && "true".equalsIgnoreCase(environment.getProperty("yun.oidc.external-security-chain"))))
            throw new IllegalStateException("local authentication requires OIDC off or explicit resource-server chain composition");
        if ("resource-server".equals(mode) && LOCAL_ISSUER.equals(environment.getProperty("yun.oidc.issuer")))
            throw new IllegalStateException("OIDC issuer must not use the reserved local issuer");
        http.authorizeHttpRequests(auth -> auth.requestMatchers("/api/local-auth/login","/actuator/health","/actuator/health/**").permitAll().anyRequest().authenticated());
        http.csrf(csrf -> csrf.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        if ("resource-server".equals(mode)) {
            var decoder=decoders.getIfUnique();if(decoder==null)throw new IllegalStateException("OIDC decoder is required for combined authentication");
            var bearer=new DefaultBearerTokenResolver();
            http.oauth2ResourceServer(resource->resource.bearerTokenResolver(request->{
                String path=request.getRequestURI().substring(request.getContextPath().length());
                if(path.startsWith("/api/open/"))return null;
                String token=bearer.resolve(request);
                return token!=null && token.matches("[A-Za-z0-9_-]{43}")?null:token;
            }).jwt(jwt->jwt.decoder(decoder)));
            http.addFilterBefore(new LocalBearerFilter(sessions,keys),BearerTokenAuthenticationFilter.class);
        } else http.addFilterBefore(new LocalBearerFilter(sessions,keys),AnonymousAuthenticationFilter.class);
        return http.build();
    }

    static final class LocalBearerFilter extends OncePerRequestFilter {
        private final LocalSessionService sessions;
        private final LocalApiKeyService keys;
        LocalBearerFilter(LocalSessionService sessions,LocalApiKeyService keys){this.sessions=sessions;this.keys=keys;}
        @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
            String path=request.getRequestURI().substring(request.getContextPath().length());
            if(path.startsWith("/api/open/")) {
                var identity=keys.authenticate(request.getHeader("X-API-Key"));
                if(identity.isEmpty()){response.sendError(HttpServletResponse.SC_UNAUTHORIZED);return;}
                String scope=null;
                if("GET".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/work-items/(?:[0-9a-fA-F-]{36}|search)")) scope="work-items:read";
                else if("POST".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/work-items")) scope="work-items:write";
                else if("POST".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/msgflow-discussions/(?:confirm|publish)")) scope="work-items:write";
                else if("GET".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/requirements/(?:[0-9a-fA-F-]{36}|search)")) scope="requirements:read";
                else if("POST".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/requirements")) scope="requirements:write";
                else if("POST".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/requirements/[0-9a-fA-F-]{36}/discussion-link-access")) scope="requirements:write";
                else if("GET".equals(request.getMethod()) && path.matches("/api/open/v1/tenants/[^/]+/projects/[^/]+/test-cases/(?:[0-9a-fA-F-]{36}|search)")) scope="test-cases:read";
                boolean allowed=scope!=null && identity.get().scopes().contains(scope);
                if("GET".equals(request.getMethod()) && path.equals("/api/open/v1/me")) allowed=true;
                if("GET".equals(request.getMethod()) && (path.equals("/api/open/v1/tenants") || path.matches("/api/open/v1/tenants/[^/]+/(?:projects|invited-projects)")))
                    allowed=identity.get().scopes().contains("work-items:read") || identity.get().scopes().contains("requirements:read") || identity.get().scopes().contains("test-cases:read");
                if(!allowed){response.sendError(HttpServletResponse.SC_FORBIDDEN);return;}
                request.setAttribute("devflow.open-api.identity",identity.get());
                setIdentity(identity.get().accountId().toString(),"open-api-key");
                chain.doFilter(request,response);return;
            }
            String header=request.getHeader("Authorization");
            if(header!=null && header.startsWith("Bearer ") && SecurityContextHolder.getContext().getAuthentication()==null){
                String token=header.substring(7);
                var id=sessions.authenticate(token);
                if(id.isPresent()){
                    setIdentity(id.get().toString(),"local-session");
                }
            }
            chain.doFilter(request,response);
        }
        private void setIdentity(String id,String kind) {
            var now=Instant.now();
            var jwt=Jwt.withTokenValue("verified-"+kind).header("alg","none").issuer(LOCAL_ISSUER).subject(id)
                    .audience(List.of("devflow")).claim("client_id",kind).issuedAt(now).expiresAt(now.plusSeconds(60)).build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,List.of()));
        }
    }
}
