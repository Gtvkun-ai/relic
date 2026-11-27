package com.relic.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

/** Test HTTP thật trên loopback, không cần Docker. Không thay thế smoke test liên service. */
class InternalServiceClientTest {
    public record Payload(Instant occurredAt, boolean read) {}
    private static final String TOKEN="test-service-token-32-bytes-minimum";
    @Test void forwardsServiceTokenAndDecodesPatchResponse() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/notice",exchange->{
            boolean valid=TOKEN.equals(exchange.getRequestHeaders().getFirst(InternalServiceClient.HEADER)) &&
                    "PATCH".equals(exchange.getRequestMethod());
            byte[] body="{\"occurredAt\":\"2026-11-27T00:00:00Z\",\"read\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(valid?200:401,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        });
        server.start();
        try {
            var c=new InternalServiceClient("http://127.0.0.1:"+server.getAddress().getPort(),TOKEN);
            var p=c.patch("/notice",Payload.class);
            assertTrue(p.read()); assertEquals(Instant.parse("2026-11-27T00:00:00Z"),p.occurredAt());
        } finally {server.stop(0);}
    }
    @Test void mapsNotFoundAndServiceFailureWithoutLeakingResponse() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/missing",e->{e.sendResponseHeaders(404,-1);e.close();});
        server.createContext("/failure",e->{e.sendResponseHeaders(500,-1);e.close();});
        server.start();
        try {
            var c=new InternalServiceClient("http://127.0.0.1:"+server.getAddress().getPort(),TOKEN);
            assertEquals(404,assertThrows(ResponseStatusException.class,()->c.get("/missing",Payload.class)).getStatusCode().value());
            assertEquals(503,assertThrows(ResponseStatusException.class,()->c.get("/failure",Payload.class)).getStatusCode().value());
        } finally {server.stop(0);}
    }
    @Test void circuitRejectsAfterFailuresButIgnoresNotFound() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var hits=new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/missing",e->{e.sendResponseHeaders(404,-1);e.close();});
        server.createContext("/failure",e->{hits.incrementAndGet();e.sendResponseHeaders(500,-1);e.close();});
        server.start();
        try {
            var c=new InternalServiceClient("http://127.0.0.1:"+server.getAddress().getPort(),TOKEN);
            for(int i=0;i<8;i++) assertEquals(404,assertThrows(ResponseStatusException.class,()->c.get("/missing",Payload.class)).getStatusCode().value());
            for(int i=0;i<6;i++) assertEquals(503,assertThrows(ResponseStatusException.class,()->c.get("/failure",Payload.class)).getStatusCode().value());
            assertEquals(5,hits.get(),"Request thứ 6 không được gọi sang service lỗi");
        } finally {server.stop(0);}
    }
}
