package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantAdministrationPort;
import com.yunect.devflow.tenant.api.TenantMemberAdministrationPort;
import java.util.Arrays;
import java.util.UUID;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Shared-store local setup; tenant authorization never grants project permissions. */
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/local-members")
@ConditionalOnExpression("'${devflow.local-auth.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
final class LocalTenantMemberController {
    private final OidcContextFactory identities;private final TenantAdministrationPort admins;private final TenantMemberAdministrationPort memberships;
    private final LocalAccountStore accounts;private final TransactionTemplate transactions;
    LocalTenantMemberController(OidcContextFactory identities,TenantAdministrationPort admins,TenantMemberAdministrationPort memberships,DataSource source){
        this.identities=identities;this.admins=admins;this.memberships=memberships;this.accounts=new LocalAccountStore(source,new Pbkdf2PasswordHasher());this.transactions=new TransactionTemplate(new DataSourceTransactionManager(source));
    }
    record Input(String username,char[] password) { @Override public String toString(){return "Input[redacted]";} }
    record ExistingInput(String username) { }
    record Created(UUID id,String username) { }
    record Capability(boolean canManage) { }
    record Member(UUID id,String username,String status,boolean administrator) { }
    record MemberPage(List<Member> items,String nextCursor) { MemberPage {items=List.copyOf(items);} }
    @GetMapping("/capability") ResponseEntity<Capability> capability(JwtAuthenticationToken auth,@PathVariable String tenantId){
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        try{admins.requireAdministrator(actor,tenant);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Capability(true));}
        catch(com.yunect.devflow.security.api.TenantAccessDeniedException denied){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Capability(false));}
    }
    @PostMapping ResponseEntity<Created> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@RequestBody Input input){
        if(input==null||input.password()==null)throw new IllegalArgumentException("invalid account");
        try {
            if(input.password().length<12||input.password().length>1024)throw new IllegalArgumentException("invalid account");
            var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
            var id=UUID.randomUUID();
            transactions.executeWithoutResult(status->{admins.requireAdministrator(actor,tenant);accounts.create(id,input.username(),input.password());
                memberships.addMember(actor,tenant,new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));});
            return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(new Created(id,input.username()));
        } finally {Arrays.fill(input.password(),'\0');}
    }
    @PostMapping("/existing") ResponseEntity<Created> addExisting(JwtAuthenticationToken auth,@PathVariable String tenantId,@RequestBody ExistingInput input){
        if(input==null || input.username()==null)throw new IllegalArgumentException("invalid account");
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        var id=transactions.execute(status->{
            admins.requireAdministrator(actor,tenant);
            var account=accounts.lockActiveByUsername(input.username()).orElseThrow(()->new IllegalArgumentException("account unavailable"));
            try{memberships.addMember(actor,tenant,new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),true));}
            catch(org.springframework.dao.DuplicateKeyException duplicate){throw new IllegalArgumentException("member already exists");}
            return account;
        });
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(new Created(id,input.username()));
    }
    @GetMapping ResponseEntity<MemberPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@RequestParam(required=false) String after,@RequestParam(defaultValue="50") int limit){
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        var page=memberships.list(actor,tenant,LocalSecurityConfiguration.LOCAL_ISSUER,after,limit);
        var ids=page.items().stream().map(item->UUID.fromString(item.subject())).toList();var names=accounts.names(ids);
        var rows=page.items().stream().map(item->{var id=UUID.fromString(item.subject());return new Member(id,names.getOrDefault(id,"账号不可用"),item.status(),item.administrator());}).toList();
        admins.requireAdministrator(actor,tenant);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new MemberPage(rows,page.nextCursor()));
    }
    @GetMapping("/lookup") ResponseEntity<MemberPage> lookup(JwtAuthenticationToken auth,@PathVariable String tenantId,@RequestParam String username){
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        admins.requireAdministrator(actor,tenant);
        var found=accounts.findByUsername(username).flatMap(id->memberships.find(actor,tenant,new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true))
            .map(member->new Member(id,username,member.status(),member.administrator())));
        admins.requireAdministrator(actor,tenant);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new MemberPage(found.stream().toList(),null));
    }
    @PostMapping("/{id}/suspend") ResponseEntity<Void> suspend(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable UUID id){
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        memberships.suspend(actor,tenant,new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @PostMapping("/{id}/restore") ResponseEntity<Void> restore(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable UUID id){
        var tenant=new TenantId(tenantId);var actor=identities.create(auth,tenant,UUID.randomUUID().toString());
        memberships.restore(actor,tenant,new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
