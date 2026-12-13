package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalSessionService;
import com.yunect.devflow.security.local.LocalAccountStore;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.util.UUID;

@RestController
@RequestMapping("/api/local-auth")
@ConditionalOnProperty(name="devflow.local-auth.enabled",havingValue="true")
public final class LocalLoginController {
    private final LocalSessionService sessions;private final LocalAccountStore accounts;
    public LocalLoginController(LocalSessionService sessions,LocalAccountStore accounts){this.sessions=sessions;this.accounts=accounts;}
    public record Credentials(String username,String password) {}
    public record Profile(String displayName) {}
    @GetMapping("/profile") public ResponseEntity<?> profile(JwtAuthenticationToken actor) {
        if(!localSession(actor))return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        try{return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Profile(accounts.displayName(UUID.fromString(actor.getToken().getSubject()))));}
        catch(IllegalArgumentException unavailable){return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();}
    }
    @PutMapping("/profile") public ResponseEntity<?> profile(JwtAuthenticationToken actor,@RequestBody Profile input) {
        if(!localSession(actor))return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        try{if(input==null||input.displayName()==null)throw new IllegalArgumentException();var id=UUID.fromString(actor.getToken().getSubject());accounts.setDisplayName(id,input.displayName());return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Profile(accounts.displayName(id)));}
        catch(IllegalArgumentException invalid){return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();}
    }
    @GetMapping("/me") public ResponseEntity<?> me(JwtAuthenticationToken actor) {
        if(!localSession(actor))
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("issuer",LocalSecurityConfiguration.LOCAL_ISSUER,"subject",actor.getToken().getSubject()));
    }
    public record PasswordChange(char[] currentPassword,char[] newPassword) { @Override public String toString(){return "PasswordChange[redacted]";} }
    @PostMapping("/password") public ResponseEntity<Void> password(JwtAuthenticationToken actor,@RequestBody PasswordChange input) {
        if(input==null)return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();
        try {
            if(!localSession(actor))return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
            boolean changed=accounts.changePassword(UUID.fromString(actor.getToken().getSubject()),input.currentPassword(),input.newPassword());
            return changed?ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build():ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();
        } catch(IllegalArgumentException | org.yunect.foundation.security.WeakCredentialException invalid) {return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();}
        finally {if(input.currentPassword()!=null)Arrays.fill(input.currentPassword(),'\0');if(input.newPassword()!=null)Arrays.fill(input.newPassword(),'\0');}
    }
    private static boolean localSession(JwtAuthenticationToken actor) {
        return actor!=null && actor.isAuthenticated() && LocalSecurityConfiguration.LOCAL_ISSUER.equals(actor.getToken().getClaimAsString("iss"))
                && "local-session".equals(actor.getToken().getClaimAsString("client_id"));
    }
    @PostMapping("/login") public ResponseEntity<?> login(@RequestBody Credentials input,HttpServletRequest request) throws UnknownHostException {
        if(input==null || input.password()==null || input.password().length()>1024) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        String remote=request.getRemoteAddr();
        if(remote==null || !remote.matches("[0-9a-fA-F:.]{1,45}")) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        char[] password=input.password().toCharArray();
        try {
            var token=sessions.login(input.username(),password,InetAddress.getByName(remote));
            return token.<ResponseEntity<?>>map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("token",value)))
                    .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build());
        } finally { Arrays.fill(password,'\0'); }
    }
    @PostMapping("/logout") public ResponseEntity<Void> logout(@RequestHeader("Authorization") String authorization) {
        if(authorization.startsWith("Bearer ")) sessions.logout(authorization.substring(7));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
