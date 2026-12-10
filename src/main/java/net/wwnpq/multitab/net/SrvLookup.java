package net.wwnpq.multitab.net;

import com.google.common.net.InternetDomainName;
import com.google.gson.*;

import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.wwnpq.multitab.platform.PlatformStatus;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class SrvLookup {
    private record Key(String host, ProxyProfile profile) {}

    record Answer(ServerAddress address, long expires, boolean disabled) {}

    private record Record(int priority, int weight, int port, String host, int ttl) {}

    private static final Map<Key, Answer> cache = new LinkedHashMap<>();

    static boolean eligible(ServerAddress a) {
        return a.getPort() == 25565
                && InternetDomainName.isValid(a.getHost())
                && InternetDomainName.from(a.getHost()).isUnderPublicSuffix();
    }

    static ServerAddress resolve(ServerAddress address, ProxyProfile profile)
            throws UnknownHostException {
        if (!eligible(address)) return address;
        var key = new Key(address.getHost(), profile);
        Answer found;
        synchronized (cache) {
            found = cache.get(key);
        }
        if (found == null || System.nanoTime() >= found.expires) {
            try (var relay =
                    profile == null ? null : new WebRelay(profile, PlatformStatus.clientLoops())) {
                String q =
                        URLEncoder.encode(
                                "_minecraft._tcp." + address.getHost(), StandardCharsets.UTF_8);
                var url =
                        URI.create("https://cloudflare-dns.com/dns-query?type=SRV&name=" + q)
                                .toURL();
                var conn =
                        (HttpURLConnection)
                                url.openConnection(relay == null ? Proxy.NO_PROXY : relay.proxy());
                try {
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(7000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestProperty("Accept", "application/dns-json");
                    try (var input = conn.getInputStream()) {
                        byte[] bytes = input.readNBytes(65537);
                        if (bytes.length > 65536) throw new IOException("DNS response too large");
                        found = parse(new String(bytes, StandardCharsets.UTF_8), address);
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (IOException | RuntimeException e) {
                found = new Answer(address, expiry(10), false);
            }
            synchronized (cache) {
                if (cache.size() >= 256) cache.remove(cache.keySet().iterator().next());
                cache.put(key, found);
            }
        }
        if (found.disabled) throw new UnknownHostException("Minecraft service unavailable");
        return found.address;
    }

    private static long expiry(int ttl) {
        return System.nanoTime() + Math.clamp(ttl, 1, 300) * 1_000_000_000L;
    }

    static Answer parse(String text, ServerAddress original) throws IOException {
        var json = JsonParser.parseString(text).getAsJsonObject();
        int status = json.get("Status").getAsInt();
        if (status != 0 && status != 3) throw new IOException("DNS error");
        var rows = json.getAsJsonArray("Answer");
        var options = new ArrayList<Record>();
        if (rows != null)
            for (var element : rows) {
                var rr = element.getAsJsonObject();
                if (rr.get("type").getAsInt() != 33) continue;
                String[] v = rr.get("data").getAsString().strip().split("\\s+");
                if (v.length != 4) continue;
                String target = v[3].replaceFirst("\\.$", "");
                int port = Integer.parseInt(v[2]), ttl = rr.get("TTL").getAsInt();
                // An SRV target of "." explicitly disables the service.
                if (target.isEmpty()) return new Answer(original, expiry(ttl), true);
                if (port > 0 && port <= 65535)
                    options.add(
                            new Record(
                                    Integer.parseInt(v[0]),
                                    Integer.parseInt(v[1]),
                                    port,
                                    ProxyProfile.normalizeHost(target),
                                    ttl));
            }
        if (options.isEmpty()) return new Answer(original, expiry(45), false);
        int priority = options.stream().mapToInt(Record::priority).min().orElseThrow();
        options.removeIf(rr -> rr.priority != priority);
        int total = options.stream().mapToInt(Record::weight).sum();
        var chosen = options.get(ThreadLocalRandom.current().nextInt(options.size()));
        if (total > 0) {
            int roll = ThreadLocalRandom.current().nextInt(total);
            for (var rr : options)
                if ((roll -= rr.weight) < 0) {
                    chosen = rr;
                    break;
                }
        }
        return new Answer(new ServerAddress(chosen.host, chosen.port), expiry(chosen.ttl), false);
    }
}
