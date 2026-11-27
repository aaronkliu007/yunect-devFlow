package com.yunect.devflow.app;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GitLabCompareSourceTest {
 @Test void authenticatesOnlyTheConfiguredOriginAndReturnsCommitMessages() throws Exception {
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var observed=new java.util.concurrent.atomic.AtomicReference<String>();server.createContext("/api/v4/projects/123/repository/compare",exchange->{observed.set(exchange.getRequestHeaders().getFirst("PRIVATE-TOKEN"));byte[] body=("{\"compare_timeout\":false,\"commits\":[{\"id\":\""+"a".repeat(40)+"\",\"message\":\"修复 BUG-123\"}]}").getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();});server.start();try{var base="http://127.0.0.1:"+server.getAddress().getPort();var source=new GitLabCompareSource(base,"token",true);assertEquals("修复 BUG-123",source.compare(base+"/team/repo",123,"b".repeat(40),"c".repeat(40)).getFirst().message());assertEquals("token",observed.get());assertThrows(IllegalArgumentException.class,()->source.compare("http://example.com/team/repo",123,"b".repeat(40),"c".repeat(40)));assertThrows(IllegalArgumentException.class,()->new GitLabCompareSource(base,"token",false));}finally{server.stop(0);}
 }
}
