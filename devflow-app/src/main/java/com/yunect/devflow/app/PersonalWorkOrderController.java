package com.yunect.devflow.app;
import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.personal.api.PersonalWorkOrderPort.WorkKey;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/work-item-order")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.modules.personal-workbench.enabled:false}' == 'true'")
public final class PersonalWorkOrderController {
 private final OidcContextFactory identities;private final PersonalPortfolioController portfolio;private final PersonalWorkOrderPort orders;
 public PersonalWorkOrderController(OidcContextFactory identities,PersonalPortfolioController portfolio,PersonalWorkOrderPort orders){this.identities=identities;this.portfolio=portfolio;this.orders=orders;}
 public record Input(long expectedRevision,UUID requestId,List<WorkKey> items) {}
 @PutMapping public ApiResponse<Long> save(JwtAuthenticationToken auth,@RequestBody Input input){
  if(input==null)throw new IllegalArgumentException("order required");var actor=identities.authenticatedSubject(auth);var replay=orders.replay(actor,input.expectedRevision(),input.requestId(),input.items());var current=portfolio.collect(auth);if(current.incomplete() || current.orderIncomplete())throw new PersonalWorkOrderConflictException();var actual=new HashSet<WorkKey>();for(var row:current.items())actual.add(new WorkKey(row.project().project().tenantId().value(),row.project().project().localId(),row.item().id().value()));if(input.items()==null || input.items().size()!=actual.size() || !actual.equals(new HashSet<>(input.items())))throw new PersonalWorkOrderConflictException();if(replay.isPresent())return ApiResponse.success(replay.get());return ApiResponse.success(orders.save(actor,input.expectedRevision(),input.requestId(),input.items()));
 }
}
