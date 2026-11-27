package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/capacity/records")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class PersonalCapacityRecordController {
 private final OidcContextFactory identities;private final PersonalCapacityRecordPort records;
 public record Input(UUID requestId,long expectedVersion,BigDecimal standardHours,BigDecimal leaveHours,BigDecimal overtimeHours,String note){}
 public record View(PersonalCapacityRecord record){}
 public PersonalCapacityRecordController(OidcContextFactory identities,PersonalCapacityRecordPort records){this.identities=identities;this.records=records;}
 @GetMapping public ApiResponse<View> get(JwtAuthenticationToken auth,@RequestParam LocalDate date){return ApiResponse.success(new View(records.get(identities.authenticatedSubject(auth),date)));}
 @GetMapping("/history") public ApiResponse<List<PersonalCapacityRecord>> history(JwtAuthenticationToken auth,@RequestParam LocalDate date){return ApiResponse.success(records.history(identities.authenticatedSubject(auth),date));}
 @PutMapping public ApiResponse<PersonalCapacityRecord> save(JwtAuthenticationToken auth,@RequestParam LocalDate date,@RequestBody Input input){if(input==null)throw new IllegalArgumentException("input required");return ApiResponse.success(records.save(identities.authenticatedSubject(auth),date,input.requestId(),input.expectedVersion(),input.standardHours(),input.leaveHours(),input.overtimeHours(),input.note()));}
 @ExceptionHandler({IllegalStateException.class,DuplicateKeyException.class}) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(SecurityException.class) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
}
