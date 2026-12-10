package net.wwnpq.multitab.proxy;

import net.wwnpq.multitab.net.NetworkIssue;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public record ProxyCheckResult(long at, NetworkIssue issue, long tcpMillis, String country) {
    private static final Set<String> COUNTRIES;

    static {
        var codes = new HashSet<>(List.of(Locale.getISOCountries()));
        codes.add("XK");
        codes.add("EU");
        COUNTRIES = Set.copyOf(codes);
    }

    public ProxyCheckResult {
        if (at < 0 || issue == null || tcpMillis < -1) {
            throw new IllegalArgumentException("Invalid check");
        }
        country = country == null ? "" : country.toUpperCase(Locale.ROOT);
        if (!COUNTRIES.contains(country)) country = "";
    }
}
