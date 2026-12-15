package com.yunect.devflow.app;

import java.util.List;
import java.util.Objects;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Uses Foundation's locally verified and online-checked token for every draft operation. */
final class DraftLiveVerifier {
    private final JwtDecoder decoder;
    DraftLiveVerifier(JwtDecoder decoder){this.decoder=Objects.requireNonNull(decoder);}
    JwtAuthenticationToken verify(JwtAuthenticationToken authentication,String tenantId) {
        if(authentication==null||!authentication.isAuthenticated()||authentication.getToken()==null)throw new BadJwtException("Authentication required");
        var jwt=decoder.decode(authentication.getToken().getTokenValue());
        Object sid=jwt.getClaims().get("sid");
        if(!(sid instanceof String value)||value.isBlank()||value.length()>256||value.chars().anyMatch(Character::isISOControl))throw new BadJwtException("Invalid session");
        Object tenant=jwt.getClaims().get("tenant_id");
        if(!(tenant instanceof String tenantValue)||!tenantValue.equals(tenantId))throw new SecurityException("Tenant mismatch");
        return new JwtAuthenticationToken(jwt,List.of());
    }
}
