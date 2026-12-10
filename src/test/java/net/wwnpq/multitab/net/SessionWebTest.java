package net.wwnpq.multitab.net;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;

class SessionWebTest {
    @Test
    void shutdownRestoresTheSelectorInstalledByTheLauncher() {
        var original = ProxySelector.getDefault();
        var launcher = ProxySelector.of(InetSocketAddress.createUnresolved("launcher.invalid", 8080));
        try {
            ProxySelector.setDefault(launcher);
            SessionWeb.installSelector();
            var installed = ProxySelector.getDefault();
            assertNotSame(launcher, installed);
            var uri = URI.create("https://example.invalid/");
            assertEquals(launcher.select(uri), installed.select(uri));
            SessionWeb.installSelector();
            assertSame(installed, ProxySelector.getDefault());
            SessionWeb.shutdown();
            assertSame(launcher, ProxySelector.getDefault());
        } finally {
            SessionWeb.shutdown();
            ProxySelector.setDefault(original);
        }
    }

    @Test
    void shutdownRespectsASelectorInstalledLaterByAnotherMod() {
        var original = ProxySelector.getDefault();
        try {
            SessionWeb.installSelector();
            var replacement = ProxySelector.of(null);
            ProxySelector.setDefault(replacement);
            SessionWeb.shutdown();
            assertSame(replacement, ProxySelector.getDefault());
        } finally {
            SessionWeb.shutdown();
            ProxySelector.setDefault(original);
        }
    }
}
