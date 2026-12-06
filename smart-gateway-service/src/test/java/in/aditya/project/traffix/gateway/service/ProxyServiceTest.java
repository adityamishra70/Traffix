package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.dto.responseDto.HeaderRule;
import in.aditya.project.traffix.gateway.exception.GatewayPolicyException;
import in.aditya.project.traffix.gateway.model.CompiledRoute;
import in.aditya.project.traffix.gateway.model.StoredResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.util.pattern.PathPatternParser;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ProxyServiceTest {

    private final ProxyService proxy = new ProxyService();
    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startTarget() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/echo", exchange -> {
            byte[] in = exchange.getRequestBody().readAllBytes();
            String reply = exchange.getRequestMethod() + "|" + exchange.getRequestURI() + "|"
                    + exchange.getRequestHeaders().getFirst("X-Added") + "|"
                    + exchange.getRequestHeaders().getFirst("X-Removed") + "|"
                    + new String(in, StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("X-Secret", "hide-me");
            byte[] out = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(201, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.createContext("/api/slow", exchange -> {
            try { Thread.sleep(1500); } catch(InterruptedException ignored) { }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopTarget() { server.stop(0); }

    private CompiledRoute compiled(String pattern, String prefix, Integer timeoutMs, HeaderRule... rules) {
        GatewayRoute route = RouteRegistryTest.route("r1", pattern);
        route.setTargetBaseUrl(baseUrl + "/");
        route.setTargetPathPrefix(prefix);
        route.setResponseTimeoutMs(timeoutMs);
        route.setHeaderRules(Arrays.asList(rules));
        String source = pattern.endsWith("/**") ? pattern.substring(0, pattern.length() - 3) : pattern;
        return new CompiledRoute(route, new PathPatternParser().parse(pattern), source);
    }

    private static HeaderRule rule(String direction, String action, String name, String value) {
        HeaderRule rule = new HeaderRule();
        rule.setDirection(direction);
        rule.setAction(action);
        rule.setHeaderName(name);
        rule.setHeaderValue(value);
        return rule;
    }

    @Test
    void buildsTargetUri() {
        assertEquals(baseUrl + "/api/echo/5?a=1",
                proxy.targetUri(compiled("/acme/**", "/api", 1000), "/acme/echo/5", "a=1").toString());
        assertEquals(baseUrl + "/orders/7",
                proxy.targetUri(compiled("/acme/**", "/", 1000), "/acme/orders/7", null).toString());
        assertEquals(baseUrl + "/api/",
                proxy.targetUri(compiled("/acme/**", "/api/", 1000), "/acme", null).toString());
    }

    @Test
    void forwardsRequestAndAppliesHeaderRules() {
        CompiledRoute route = compiled("/acme/**", "/api", 2000,
                rule("REQUEST", "ADD", "X-Added", "yes"),
                rule("REQUEST", "REMOVE", "X-Removed", null),
                rule("RESPONSE", "REMOVE", "X-Secret", null));

        Map<String, List<String>> headers = new HashMap<String, List<String>>();
        headers.put("X-Removed", Collections.singletonList("gone"));
        headers.put("Host", Collections.singletonList("gateway.local"));

        StoredResponse response = proxy.forward(route, "POST", "/acme/echo", "q=1", headers,
                "hello".getBytes(StandardCharsets.UTF_8), "cid-1");

        assertEquals(201, response.getStatus());
        assertEquals("POST|/api/echo?q=1|yes|null|hello",
                new String(response.getBody(), StandardCharsets.UTF_8));
        assertFalse(response.getHeaders().containsKey("X-Secret"));
    }

    @Test
    void mapsTimeoutAndUnreachableTarget() {
        GatewayPolicyException timeout = assertThrows(GatewayPolicyException.class,
                () -> proxy.forward(compiled("/acme/**", "/api", 200), "GET", "/acme/slow", null,
                        new HashMap<String, List<String>>(), new byte[0], "cid"));
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, timeout.getStatus());

        server.stop(0);
        GatewayPolicyException down = assertThrows(GatewayPolicyException.class,
                () -> proxy.forward(compiled("/acme/**", "/api", 500), "GET", "/acme/echo", null,
                        new HashMap<String, List<String>>(), new byte[0], "cid"));
        assertEquals(HttpStatus.BAD_GATEWAY, down.getStatus());
    }
}
