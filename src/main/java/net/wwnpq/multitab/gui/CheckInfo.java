package net.wwnpq.multitab.gui;

import net.wwnpq.multitab.MultiTabText;
import net.wwnpq.multitab.net.NetworkIssue;
import net.wwnpq.multitab.proxy.ProxyCheckResult;

import java.util.ArrayList;

final class CheckInfo {
    static int color(NetworkIssue issue) {
        return issue == NetworkIssue.OK
                ? 0xff94e7a5
                : issue == NetworkIssue.UPDATED ? 0xffcccccc : 0xffffaaa0;
    }

    static String location(ProxyCheckResult r) {
        return switch (r.country()) {
            case "GB" -> "UK";
            case "US" -> "USA";
            default -> r.country();
        };
    }

    static String metrics(ProxyCheckResult r) {
        var parts = new ArrayList<String>();
        if (!r.country().isEmpty()) parts.add(location(r));
        if (r.tcpMillis() >= 0)
            parts.add(
                    MultiTabText.tr("check.tcp", r.tcpMillis() == 0 ? "<1" : Long.toString(r.tcpMillis()))
                            .getString());
        return String.join(" · ", parts);
    }
}
