package ma.fiq.submission.service.analysis;



import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Follows redirects of a reported link without ever trusting it. Every hop: http(s) on its default port only, DNS
 * resolved once, all answers must be public, and the socket connects to that exact address, so a name cannot be
 * re-pointed at an internal host between check and use. Headers only, never the body.
 */
public class SafeUrlInspector {
    private static final Logger log = LoggerFactory.getLogger(SafeUrlInspector.class);
    private static final int MAX_HOPS = 4;
    private static final int TIMEOUT_MS = 2500;
    private static final int MAX_HEADER_BYTES = 8192;

    public record Trail(List<String> hosts, boolean blocked) {}

    public Trail follow(String canonicalUrl) {
        List<String> hosts = new ArrayList<>();
        URI uri;
        try {
            uri = URI.create("http://" + canonicalUrl);
            for (int hop = 0; hop < MAX_HOPS; hop++) {
                String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);
                if (host == null || !(uri.getScheme().equals("http") || uri.getScheme().equals("https")) || (uri.getPort() != -1 && uri.getPort() != 80 && uri.getPort() != 443)) return new Trail(hosts, true);
                InetAddress target = resolvePublic(host);
                if (target == null) return new Trail(hosts, true);
                hosts.add(host);
                String location = head(uri, host, target);
                if (location == null) break;
                uri = uri.resolve(location);
            }
        } catch (IOException | IllegalArgumentException e) {
            log.debug("Link not followed further: {}", e.getClass().getSimpleName());
        }
        return new Trail(hosts, false);
    }

    /** Null when the name resolves to anything that is not a public unicast address. */
    public static InetAddress resolvePublic(String host) throws IOException {
        InetAddress[] all = InetAddress.getAllByName(host);
        for (InetAddress a : all) if (!isPublic(a)) return null;
        return all[0];
    }

    public static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            int first = b[0] & 0xff;
            if ((first & 0xfe) == 0xfc) return false; // unique local
            if ((first & 0xe0) != 0x20) return false; // only 2000::/3 is global unicast
            if (first == 0x20 && (b[1] & 0xff) == 0x02) return false; // 6to4 can embed private IPv4
            return !(first == 0x20 && (b[1] & 0xff) == 0x01 && b[2] == 0 && b[3] == 0); // Teredo
        }
        int x = b[0] & 0xff;
        int y = b[1] & 0xff;
        int z = b[2] & 0xff;
        return !(x == 0 || x >= 224 || (x == 100 && y >= 64 && y < 128) || (x == 192 && y == 0) || (x == 198 && (y == 18 || y == 19)) || (x == 198 && y == 51 && z == 100) || (x == 203 && y == 0 && z == 113));
    }

    private static String head(URI uri, String host, InetAddress address) throws IOException {
        boolean tls = uri.getScheme().equals("https");
        int port = uri.getPort() > 0 ? uri.getPort() : tls ? 443 : 80;
        try (Socket plain = new Socket()) {
            plain.connect(new InetSocketAddress(address, port), TIMEOUT_MS);
            plain.setSoTimeout(TIMEOUT_MS);
            Socket socket = plain;
            if (tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
                SSLParameters p = ssl.getSSLParameters();
                p.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(p);
                ssl.startHandshake();
                socket = ssl;
            }
            String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath()) + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            socket.getOutputStream().write(("HEAD " + path + " HTTP/1.1\r\nHost: " + host + "\r\nUser-Agent: link-check/1.0\r\nAccept: */*\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            var in = socket.getInputStream();
            var out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            long deadline = System.nanoTime() + TIMEOUT_MS * 1_000_000L;
            int n;
            while (out.size() < MAX_HEADER_BYTES && System.nanoTime() < deadline && (n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                if (out.toString(StandardCharsets.ISO_8859_1).contains("\r\n\r\n")) break;
            }
            String[] lines = out.toString(StandardCharsets.ISO_8859_1).split("\r\n");
            if (lines.length == 0 || !lines[0].matches("HTTP/1\\.[01] 3\\d\\d.*")) return null;
            for (String line : lines) if (line.regionMatches(true, 0, "location:", 0, 9)) return line.substring(9).strip();
            return null;
        }
    }
}
