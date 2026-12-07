package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.security.local.LocalApiKeyService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Identifies the owner and scope of the credential already verified by the API-key filter. */
@RestController
@ConditionalOnProperty(name="devflow.local-auth.enabled",havingValue="true")
final class OpenApiIdentityController {
    private final LocalAccountStore accounts;
    OpenApiIdentityController(LocalAccountStore accounts) { this.accounts=accounts; }
    record Identity(UUID accountId,String username,Set<String> scopes) { }

    @GetMapping("/api/open/v1/me")
    ResponseEntity<Identity> me(HttpServletRequest request) {
        if (!(request.getAttribute("devflow.open-api.identity") instanceof LocalApiKeyService.Identity identity))
            return ResponseEntity.status(401).cacheControl(CacheControl.noStore()).build();
        var username=accounts.names(List.of(identity.accountId())).get(identity.accountId());
        if (username==null) return ResponseEntity.status(401).cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Identity(identity.accountId(),username,identity.scopes()));
    }
}
