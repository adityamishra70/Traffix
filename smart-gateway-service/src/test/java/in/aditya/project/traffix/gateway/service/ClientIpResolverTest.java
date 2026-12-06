package in.aditya.project.traffix.gateway.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {

    @Test
    void ignoresForwardedHeaderFromUntrustedPeer() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.1");
        assertEquals("9.9.9.9", resolver.resolve("9.9.9.9", "1.1.1.1"));
    }

    @Test
    void usesForwardedClientBehindTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.1, 10.0.0.2");
        assertEquals("1.1.1.1", resolver.resolve("10.0.0.1", "1.1.1.1"));
        // spoofed leftmost entry is skipped; the rightmost untrusted hop wins
        assertEquals("2.2.2.2", resolver.resolve("10.0.0.1", "6.6.6.6, 2.2.2.2, 10.0.0.2"));
    }

    @Test
    void defaultsToRemoteAddress() {
        ClientIpResolver resolver = new ClientIpResolver("");
        assertEquals("1.2.3.4", resolver.resolve("1.2.3.4", "5.6.7.8"));
        assertEquals("1.2.3.4", resolver.resolve("1.2.3.4", null));
    }
}
