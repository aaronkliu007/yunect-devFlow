package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalApiKeyService;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/local-auth/api-keys")
@ConditionalOnProperty(name="devflow.local-auth.enabled",havingValue="true")
public final class LocalApiKeyController {
    private final LocalApiKeyService keys;
    public LocalApiKeyController(LocalApiKeyService keys){this.keys=keys;}
    public record Input(String name,Set<String> scopes,int validDays) {}
    @GetMapping public ResponseEntity<?> list(JwtAuthenticationToken actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(keys.list(owner(actor)));
    }
    @PostMapping public ResponseEntity<?> create(JwtAuthenticationToken actor,@RequestBody Input input) {
        if(input==null || input.scopes()==null || input.validDays()<1 || input.validDays()>90) return ResponseEntity.badRequest().build();
        var issued=keys.issue(owner(actor),input.name(),input.scopes(),Duration.ofDays(input.validDays()));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(issued);
    }
    @DeleteMapping("/{key}") public ResponseEntity<Void> revoke(JwtAuthenticationToken actor,@PathVariable("key") UUID key) {
        keys.revoke(owner(actor),key);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    private UUID owner(JwtAuthenticationToken actor) {
        if(actor==null || !actor.isAuthenticated() || !LocalSecurityConfiguration.LOCAL_ISSUER.equals(actor.getToken().getIssuer().toExternalForm())) throw new SecurityException("local account required");
        return UUID.fromString(actor.getToken().getSubject());
    }
}
