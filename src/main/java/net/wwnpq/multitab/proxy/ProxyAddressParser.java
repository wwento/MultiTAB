package net.wwnpq.multitab.proxy;

import io.netty.util.NetUtil;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.*;

public final class ProxyAddressParser {
    private static final Pattern ENDPOINT =
            Pattern.compile("^(\\[[^]]+]|[^:/@\\s]+):([0-9]{1,5})(?::([^:]+):(.*))?$");

    public record Parsed(
            ProxyProtocol protocol, String host, int port, String user, String password) {
        @Override
        public String toString() {
            return protocol + " " + host + ":" + port;
        }
    }

    public static boolean looksLikeAddress(String text) {
        String s = text.strip();
        if (NetUtil.isValidIpV6Address(s)) return false;
        int at = s.lastIndexOf('@');
        return s.contains("://")
                || at >= 0
                        && (ENDPOINT.matcher(s.substring(at + 1)).matches()
                                || ENDPOINT.matcher(s.substring(0, at)).matches())
                || ENDPOINT.matcher(s).matches()
                || s.split(":", -1).length == 4 && s.matches(".*:[0-9]{1,5}$");
    }

    public static Parsed parse(String value, ProxyProtocol selected) {
        String text = value.strip(), user = "", password = "";
        if (text.length() > 2048 || text.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("import");
        try {
            int scheme = text.indexOf("://");
            if (scheme >= 0) {
                selected =
                        switch (text.substring(0, scheme).toLowerCase(Locale.ROOT)) {
                            case "socks5", "socks5h" -> ProxyProtocol.SOCKS5;
                            case "socks4", "socks4a" -> ProxyProtocol.SOCKS4A;
                            case "http" -> ProxyProtocol.HTTP;
                            case "https" -> ProxyProtocol.HTTPS;
                            default -> throw new IllegalArgumentException();
                        };
                text = text.substring(scheme + 3);
                if (text.endsWith("/")) text = text.substring(0, text.length() - 1);
            }
            Matcher providerFields = ENDPOINT.matcher(text);
            boolean fullFields = providerFields.matches() && providerFields.group(3) != null;
            int at = fullFields ? -1 : text.lastIndexOf('@');
            if (at >= 0) {
                String left = text.substring(0, at), right = text.substring(at + 1);
                boolean endpointFirst =
                        scheme < 0
                                && !ENDPOINT.matcher(right).matches()
                                && ENDPOINT.matcher(left).matches();
                String[] credentials = (endpointFirst ? right : left).split(":", 2);
                user = decode(credentials[0]);
                password = credentials.length < 2 ? "" : decode(credentials[1]);
                text = endpointFirst ? left : right;
            }
            Matcher m = ENDPOINT.matcher(text);
            String host;
            int port;
            if (m.matches()) {
                host = m.group(1);
                port = Integer.parseInt(m.group(2));
                if (m.group(3) != null) {
                    if (at >= 0) throw new IllegalArgumentException();
                    user = m.group(3);
                    password = m.group(4);
                }
            } else if (scheme < 0 && at < 0 && text.split(":", -1).length == 4) {
                var parts = text.split(":", -1);
                user = parts[0];
                password = parts[1];
                host = parts[2];
                port = Integer.parseInt(parts[3]);
            } else if (scheme >= 0 && (!text.contains(":") || NetUtil.isValidIpV6Address(text) && text.startsWith("["))) {
                host = text;
                port =
                        switch (selected) {
                            case HTTP -> 80;
                            case HTTPS -> 443;
                            default -> 1080;
                        };
            } else throw new IllegalArgumentException();
            ProxyProfile.validateConnection(selected, port, user, password);
            return new Parsed(selected, ProxyProfile.normalizeHost(host), port, user, password);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("import");
        }
    }

    private static String decode(String s) {
        return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
