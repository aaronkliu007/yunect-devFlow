package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.GitLabBackfillService;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;

/** Authenticated compare against a single administrator-configured instance. */
final class GitLabCompareSource implements GitLabBackfillService.Source {
 private static final int MAX_BODY=8*1024*1024;
 private final URI base;private final String token;private final HttpClient client;private final JsonMapper json=JsonMapper.builder().build();
 GitLabCompareSource(String baseUrl,String token,boolean allowHttp){
  try{var u=URI.create(baseUrl);if(u.getHost()==null||u.getRawUserInfo()!=null||u.getRawQuery()!=null||u.getRawFragment()!=null||!("https".equalsIgnoreCase(u.getScheme())||allowHttp&&"http".equalsIgnoreCase(u.getScheme()))||u.getRawPath().contains("..")||u.getRawPath().contains("%")||token==null||token.isBlank()||token.indexOf('\n')>=0||token.indexOf('\r')>=0)throw new IllegalArgumentException();String value=u.toString();this.base=URI.create(value.endsWith("/")?value.substring(0,value.length()-1):value);this.token=token;this.client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();}catch(RuntimeException invalid){throw new IllegalArgumentException("invalid GitLab source configuration");}
 }
 private static int port(URI u){return u.getPort()==-1?("https".equalsIgnoreCase(u.getScheme())?443:80):u.getPort();}
 @Override public List<GitLabBackfillService.VerifiedCommit> compare(String repository,long projectId,String before,String after){
  URI repo;try{repo=URI.create(repository);}catch(RuntimeException invalid){throw new IllegalArgumentException("repository origin mismatch");}String prefix=base.getRawPath();if(repo.getHost()==null||repo.getRawUserInfo()!=null||repo.getRawQuery()!=null||repo.getRawFragment()!=null||!repo.getScheme().equalsIgnoreCase(base.getScheme())||!repo.getHost().equalsIgnoreCase(base.getHost())||port(repo)!=port(base)||(!prefix.isEmpty()&&!repo.getRawPath().startsWith(prefix+"/"))||projectId<1||before==null||after==null||!before.matches("(?i)[0-9a-f]{40}|[0-9a-f]{64}")||!after.matches("(?i)[0-9a-f]{40}|[0-9a-f]{64}"))throw new IllegalArgumentException("repository origin or range mismatch");
  var uri=URI.create(base+"/api/v4/projects/"+projectId+"/repository/compare?from="+before+"&to="+after+"&straight=true");var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).header("PRIVATE-TOKEN",token).header("Accept","application/json").GET().build();
  try{var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());try(var stream=response.body()){if(response.statusCode()!=200)throw new IllegalStateException("GitLab compare unavailable");byte[] body=stream.readNBytes(MAX_BODY+1);if(body.length>MAX_BODY)throw new IllegalStateException("GitLab compare too large");var root=json.readTree(body);var commits=root.path("commits");if(!commits.isArray()||commits.size()>1000||root.path("compare_timeout").asBoolean(false))throw new IllegalStateException("GitLab compare incomplete");var result=new ArrayList<GitLabBackfillService.VerifiedCommit>();for(var c:commits){var id=c.path("id");var message=c.path("message");if(!id.isTextual()||!message.isTextual())throw new IllegalStateException("GitLab compare invalid");result.add(new GitLabBackfillService.VerifiedCommit(id.asText(),message.asText()));}return List.copyOf(result);}}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException("GitLab compare interrupted");}catch(java.io.IOException unavailable){throw new IllegalStateException("GitLab compare unavailable");}
 }
}
