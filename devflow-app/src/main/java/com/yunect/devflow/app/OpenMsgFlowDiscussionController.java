package com.yunect.devflow.app;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

/** API-key entry point for the same authorized, retryable discussion handoff. */
@RestController
@RequestMapping("/api/open/v1/tenants/{tenant}/projects/{project}/msgflow-discussions")
@ConditionalOnExpression("'${devflow.local-auth.enabled:false}' == 'true' && '${devflow.msgflow.open-api.enabled:false}' == 'true'")
@org.springframework.context.annotation.Conditional(MsgFlowConfiguredCondition.class)
final class OpenMsgFlowDiscussionController {
    private final MsgFlowDiscussionController workflow;
    OpenMsgFlowDiscussionController(MsgFlowDiscussionController workflow){this.workflow=workflow;}
    @PostMapping("/confirm") ResponseEntity<MsgFlowDiscussionController.Confirmation> confirm(JwtAuthenticationToken actor,
            @PathVariable("tenant") String tenant,@PathVariable("project") String project,@RequestBody MsgFlowDiscussionController.Confirm input){
        return workflow.confirm(actor,tenant,project,input);
    }
    @PostMapping("/publish") ResponseEntity<Void> publish(JwtAuthenticationToken actor,
            @PathVariable("tenant") String tenant,@PathVariable("project") String project,@RequestBody MsgFlowDiscussionController.Existing input){
        return workflow.publish(actor,tenant,project,input);
    }
}
