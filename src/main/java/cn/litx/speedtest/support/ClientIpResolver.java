package cn.litx.speedtest.support;

import java.net.InetAddress;
import org.springframework.web.reactive.function.server.ServerRequest;

/**
 * Resolves the client address used as the rate limiting key.
 *
 * <p>Forwarded headers are intentionally not trusted here. Operators should
 * configure Halo or the reverse proxy so that {@code remoteAddress} already
 * reflects the real client address.</p>
 */
public final class ClientIpResolver {

    private ClientIpResolver() {
    }

    public static String resolve(ServerRequest request) {
        return request.remoteAddress()
            .map(address -> {
                InetAddress inetAddress = address.getAddress();
                return inetAddress != null
                    ? inetAddress.getHostAddress()
                    : address.getHostString();
            })
            .orElse("unknown");
    }
}