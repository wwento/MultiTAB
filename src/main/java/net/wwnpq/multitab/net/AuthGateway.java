package net.wwnpq.multitab.net;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.*;
import java.net.*;
import java.util.*;

final class AuthGateway implements AutoCloseable {
    private final ServerSocket listener;
    private final Proxy startup, local;
    private final Set<Socket> clients = new HashSet<>();
    private Proxy route;

    AuthGateway(Proxy startup) throws IOException {
        this.startup = startup;
        route = startup;
        listener = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
        local = new Proxy(Proxy.Type.HTTP, listener.getLocalSocketAddress());
        Thread.ofVirtual()
                .name("MultiTAB account HTTP")
                .start(
                        () -> {
                            try {
                                while (!listener.isClosed()) dispatch(listener.accept());
                            } catch (IOException ignored) {
                                close();
                            }
                        });
    }

    Proxy local() {
        return local;
    }

    synchronized void select(Proxy active) {
        route = active == null ? startup : active;
        // Authlib keeps the gateway address across sessions. A keep-alive connection would still use the old route.
        for (var c : clients)
            try {
                c.close();
            } catch (IOException ignored) {
            }
        clients.clear();
    }

    private synchronized void dispatch(Socket client) throws IOException {
        if (listener.isClosed() || clients.size() >= 48) {
            client.close();
            return;
        }
        clients.add(client);
        var selected = route;
        Thread.ofVirtual()
                .name("MultiTAB account request")
                .start(() -> forward(client, selected));
    }

    private void forward(Socket client, Proxy selected) {
        try (client;
                var upstream =
                        new Socket(
                                selected.type() == Proxy.Type.SOCKS ? selected : Proxy.NO_PROXY)) {
            client.setSoTimeout(10000);
            var input = new BufferedInputStream(client.getInputStream());
            var output = client.getOutputStream();
            if (selected.type() == Proxy.Type.HTTP) {
                upstream.connect(selected.address(), 7000);
            } else {
                var head = RelayRequest.readHttp(input);
                var target =
                        selected.type() == Proxy.Type.SOCKS
                                ? InetSocketAddress.createUnresolved(head.host(), head.port())
                                : new InetSocketAddress(head.host(), head.port());
                upstream.connect(target, 7000);
                if (head.forward() == null)
                    output.write(
                            "HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(ISO_8859_1));
                else upstream.getOutputStream().write(head.forward());
            }
            client.setSoTimeout(0);
            Thread.ofVirtual()
                    .start(
                            () -> {
                                try {
                                    input.transferTo(upstream.getOutputStream());
                                    upstream.shutdownOutput();
                                } catch (IOException ignored) {
                                    try {
                                        upstream.close();
                                    } catch (IOException closed) {
                                    }
                                }
                            });
            upstream.getInputStream().transferTo(output);
        } catch (IOException | RuntimeException ignored) {
        } finally {
            synchronized (this) {
                clients.remove(client);
            }
        }
    }

    @Override
    public synchronized void close() {
        try {
            listener.close();
        } catch (IOException ignored) {
        }
        select(null);
    }
}
