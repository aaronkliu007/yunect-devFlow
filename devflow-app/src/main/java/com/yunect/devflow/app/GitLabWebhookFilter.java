package com.yunect.devflow.app;
import com.yunect.devflow.code.internal.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
/** Narrow opt-in endpoint with its own credential, handled before the OIDC filter. */
public final class GitLabWebhookFilter implements Filter {
 private static final int MAX_BODY=256*1024;
 private static final Pattern PATH=Pattern.compile("^/hooks/gitlab/(?:(?<tenant>[a-z0-9][a-z0-9_-]{0,63})/)?(?<binding>[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$");
 record Services(GitLabBindingService bindings,GitLabPushIngestor ingest,GitLabPipelineEvents pipelines){}
 interface Resolver {Services resolve(String tenant,UUID id,String secret);}
 private final Resolver resolver;private final JsonMapper json=JsonMapper.builder().build();
 public GitLabWebhookFilter(GitLabBindingService bindings,GitLabPushIngestor ingest){this(bindings,ingest,null);}
 public GitLabWebhookFilter(GitLabBindingService bindings,GitLabPushIngestor ingest,GitLabPipelineEvents pipelines){Objects.requireNonNull(bindings);Objects.requireNonNull(ingest);this.resolver=(tenant,id,secret)->{if(tenant!=null)throw new SecurityException("invalid webhook credential");bindings.authenticate(id,secret);return new Services(bindings,ingest,pipelines);};}
 GitLabWebhookFilter(Resolver resolver){this.resolver=Objects.requireNonNull(resolver);}
 private static String text(JsonNode n){if(n==null||!n.isTextual())throw new IllegalArgumentException("text required");return n.asText();}
 public void doFilter(ServletRequest raw,ServletResponse rawResponse,FilterChain chain)throws IOException,ServletException{
  if(!(raw instanceof HttpServletRequest req)||!(rawResponse instanceof HttpServletResponse res)){chain.doFilter(raw,rawResponse);return;}
  String uri=req.getRequestURI(),context=req.getContextPath();if(uri==null||!uri.startsWith(context+"/hooks/gitlab/")){chain.doFilter(raw,rawResponse);return;}var match=PATH.matcher(uri.substring(context.length()));res.setHeader("Cache-Control","no-store");if(!match.matches()){res.setStatus(404);return;}if(!"POST".equals(req.getMethod())){res.setHeader("Allow","POST");res.setStatus(405);return;}
  UUID id=UUID.fromString(match.group("binding"));String secret=req.getHeader("X-Gitlab-Token");Services services;
  try{services=resolver.resolve(match.group("tenant"),id,secret);}catch(SecurityException e){res.setStatus(403);return;}
  var ingest=services.ingest();var pipelines=services.pipelines();
  String kind=req.getHeader("X-Gitlab-Event");if(!"Push Hook".equals(kind)&&!("Pipeline Hook".equals(kind)&&pipelines!=null)){res.setStatus(400);return;}
  String event=req.getHeader("webhook-id"),legacy=req.getHeader("Idempotency-Key");if(event!=null&&!event.isBlank()&&legacy!=null&&!legacy.isBlank()&&!event.equals(legacy)){res.setStatus(400);return;}if(event==null||event.isBlank())event=legacy;if(event==null||!event.matches("[A-Za-z0-9._:-]{1,128}")){res.setStatus(400);return;}
  String encoding=req.getHeader("Content-Encoding"),contentType=req.getContentType();if(encoding!=null&&!encoding.equalsIgnoreCase("identity")||contentType==null||!contentType.toLowerCase(Locale.ROOT).split(";",2)[0].trim().equals("application/json")){res.setStatus(415);return;}
  if(req.getContentLengthLong()>MAX_BODY){res.setStatus(413);return;}byte[] body=req.getInputStream().readNBytes(MAX_BODY+1);if(body.length>MAX_BODY){res.setStatus(413);return;}
  try{JsonNode root=json.readTree(body);if(root==null)throw new IllegalArgumentException("event required");if("Pipeline Hook".equals(kind)){if(!"pipeline".equals(text(root.path("object_kind"))))throw new IllegalArgumentException("pipeline required");var project=root.path("project");var attributes=root.path("object_attributes");var projectId=project.path("id");var pipelineId=attributes.path("id");if(!projectId.isIntegralNumber()||!projectId.canConvertToLong()||!pipelineId.isIntegralNumber()||!pipelineId.canConvertToLong())throw new IllegalArgumentException("invalid fields");pipelines.capture(id,secret,event,new GitLabPipelineEvents.Input(projectId.asLong(),text(project.path("web_url")),pipelineId.asLong(),text(attributes.path("sha")),text(attributes.path("ref")),text(attributes.path("status")),text(attributes.path("url"))));}else{if(!"push".equals(text(root.path("object_kind"))))throw new IllegalArgumentException("push required");var project=root.path("project_id");var total=root.path("total_commits_count");var array=root.path("commits");if(!project.isIntegralNumber()||!project.canConvertToLong()||!total.isIntegralNumber()||!total.canConvertToInt()||!array.isArray()||array.size()>100)throw new IllegalArgumentException("invalid fields");var commits=new ArrayList<GitLabPushIngestor.Commit>();for(var node:array)commits.add(new GitLabPushIngestor.Commit(text(node.path("id")),text(node.path("url")),text(node.path("message"))));if(root.has("before")||root.has("after"))ingest.capture(id,secret,event,project.asLong(),text(root.path("project").path("web_url")),text(root.path("ref")),total.asInt(),commits,text(root.path("before")),text(root.path("after")));else ingest.capture(id,secret,event,project.asLong(),text(root.path("project").path("web_url")),text(root.path("ref")),total.asInt(),commits);}res.setStatus(200);
  }catch(SecurityException e){res.setStatus(403);}catch(CodeReferenceConflictException e){res.setStatus(409);}catch(IllegalArgumentException|tools.jackson.core.JacksonException e){res.setStatus(400);}
 }
}
