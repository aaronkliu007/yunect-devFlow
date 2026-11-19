package com.yunect.devflow.app;
import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.*;
@RestController
@RequestMapping("/api/v1/my/workbench/preferences")
@ConditionalOnProperty(prefix="devflow.modules.personal-workbench",name="enabled",havingValue="true")
public final class WorkbenchPreferencesController {
 private final OidcContextFactory identities;private final WorkbenchPreferencesPort preferences;
 public WorkbenchPreferencesController(OidcContextFactory identities,WorkbenchPreferencesPort preferences){this.identities=identities;this.preferences=preferences;}
 public record Input(long expectedRevision,UUID requestId,String preset,List<String> order,Set<String> hidden){}
 @GetMapping public ApiResponse<WorkbenchPreferences> get(JwtAuthenticationToken auth){return ApiResponse.success(preferences.get(identities.authenticatedSubject(auth)));}
 @PutMapping public ApiResponse<WorkbenchPreferences> save(JwtAuthenticationToken auth,@RequestBody Input input){return ApiResponse.success(preferences.save(identities.authenticatedSubject(auth),input.expectedRevision(),input.requestId(),input.preset(),input.order(),input.hidden()));}
}
