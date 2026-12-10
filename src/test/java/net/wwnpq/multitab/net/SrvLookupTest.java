package net.wwnpq.multitab.net;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.client.multiplayer.resolver.ServerAddress;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class SrvLookupTest {
    final ServerAddress named = new ServerAddress("play.example.com", 25565);

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "10.0.0.1", "::1", "friends.invalid", "host.local"})
    void doesNotAskPublicDnsForPrivateAddresses(String host) {
        assertFalse(SrvLookup.eligible(new ServerAddress(host, 25565)));
    }

    @Test
    void onlyDefaultPortUsesSrv() {
        assertTrue(SrvLookup.eligible(named));
        assertFalse(SrvLookup.eligible(new ServerAddress("play.example.com", 25580)));
    }

    @Test
    void lowestPriorityAndPort() throws Exception {
        String json =
                "{\"Status\":0,\"Answer\":[{\"type\":33,\"TTL\":120,\"data\":\"1 0 25565"
                    + " alt.example.com.\"},{\"type\":33,\"TTL\":120,\"data\":\"0 5 25698"
                    + " srv.example.com.\"}]}";
        var srv = SrvLookup.parse(json, named);
        assertEquals(25698, srv.address().getPort());
        assertEquals("srv.example.com", srv.address().getHost());
        assertFalse(srv.disabled());
    }

    @Test
    void intentionallyDisabled() throws Exception {
        assertTrue(
                SrvLookup.parse(
                                "{\"Status\":0,\"Answer\":[{\"type\":33,\"TTL\":20,\"data\":\"0 0 0"
                                    + " .\"}]}",
                                named)
                        .disabled());
    }

    @Test
    void negativeAnswerKeepsHostname() throws Exception {
        assertSame(named, SrvLookup.parse("{\"Status\":3}", named).address());
    }
}
