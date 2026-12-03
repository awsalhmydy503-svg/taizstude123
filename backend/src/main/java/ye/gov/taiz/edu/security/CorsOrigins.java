package ye.gov.taiz.edu.security;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;

final class CorsOrigins {
    private CorsOrigins() {}

    static List<String> parse(String configured) {
        if (configured == null || configured.isBlank()) throw invalid();
        var allowed = new LinkedHashSet<String>();
        for (String entry : configured.split(",", -1)) {
            String origin = entry.trim();
            URI uri;
            try { uri = URI.create(origin); }
            catch (IllegalArgumentException ex) { throw invalid(); }
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            boolean loopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
            if (host == null || (!"https".equals(scheme) && !("http".equals(scheme) && loopback))
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !"".equals(uri.getRawPath()) || origin.contains("*") || port == 0 || port > 65535
                    || !origin.equals(scheme + "://" + host + (port < 0 ? "" : ":" + port))) {
                throw invalid();
            }
            allowed.add(origin);
        }
        return List.copyOf(allowed);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Configure explicit HTTPS or loopback HTTP origins without paths, wildcards or credentials");
    }
}
