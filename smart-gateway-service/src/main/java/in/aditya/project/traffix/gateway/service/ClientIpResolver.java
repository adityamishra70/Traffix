package in.aditya.project.traffix.gateway.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;

// Finds the real client address for rate limiting.
// X-Forwarded-For is only believed when the direct peer is a configured trusted proxy,
// otherwise any client could spoof it to dodge its limit. Walks the header from the right and
// returns the first address that is not itself a trusted proxy.

@Component
public class ClientIpResolver {

    private final Set<String> trustedProxies;

    public ClientIpResolver(@Value("${gateway.trusted-proxies:}") String trusted) {
        Set<String> set = new HashSet<String>();
        for(String entry : trusted.split(",")) {
            if(!entry.trim().isEmpty()) {
                set.add(entry.trim());
            }
        }
        this.trustedProxies = set;
    }

    public String resolve(HttpServletRequest request) {
        return resolve(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"));
    }

    String resolve(String remoteAddr, String forwardedFor) {
        if(forwardedFor == null || forwardedFor.trim().isEmpty() || !trustedProxies.contains(remoteAddr)) {
            return remoteAddr;
        }
        String[] hops = forwardedFor.split(",");
        for(int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if(!hop.isEmpty() && !trustedProxies.contains(hop)) {
                return hop;
            }
        }
        return remoteAddr;
    }
}
