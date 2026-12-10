package net.wwnpq.multitab.net;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import com.google.common.net.HostAndPort;

import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.*;
import java.net.*;
import java.util.Locale;

record RelayRequest(String host, int port, byte[] forward, boolean socks) {
    static RelayRequest readSocks5(InputStream stream, OutputStream output) throws IOException {
        var in = new DataInputStream(stream);
        if (in.readUnsignedByte() != 5) throw new IOException("SOCKS version");
        byte[] methods = new byte[in.readUnsignedByte()];
        in.readFully(methods);
        boolean supported = false;
        for (byte method : methods) if (method == 0) supported = true;
        output.write(new byte[] {5, (byte) (supported ? 0 : 255)});
        output.flush();
        if (!supported
                || in.readUnsignedByte() != 5
                || in.readUnsignedByte() != 1
                || in.readUnsignedByte() != 0) throw new IOException("SOCKS CONNECT required");
        int type = in.readUnsignedByte();
        int len =
                switch (type) {
                    case 1 -> 4;
                    case 4 -> 16;
                    case 3 -> in.readUnsignedByte();
                    default -> throw new IOException("SOCKS address");
                };
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        String host =
                type == 3
                        ? new String(bytes, ISO_8859_1)
                        : InetAddress.getByAddress(bytes).getHostAddress();
        int port = in.readUnsignedShort();
        if (port == 0) throw new IOException("SOCKS port");
        return new RelayRequest(ProxyProfile.normalizeHost(host), port, null, true);
    }

    static RelayRequest readHttp(InputStream input) throws IOException {
        var header = new ByteArrayOutputStream();
        int last = 0;
        do {
            int b = input.read();
            if (b < 0) throw new EOFException();
            header.write(b);
            last = (last << 8) | b;
            if (header.size() > 32768) throw new IOException("Header limit");
        } while (last != 0x0d0a0d0a);
        String[] lines = header.toString(ISO_8859_1).split("\r\n");
        String[] request = lines[0].split(" ", -1);
        if (request.length != 3 || !request[2].matches("HTTP/1\\.[01]"))
            throw new IOException("Invalid request");
        String host;
        int port;
        byte[] forward = null;
        if (request[0].equals("CONNECT")) {
            var address = HostAndPort.fromString(request[1]);
            host = address.getHost();
            port = address.getPort();
        } else {
            var uri = URI.create(request[1]);
            if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null)
                throw new IOException("HTTP URL required");
            host = uri.getHost();
            port = uri.getPort() == -1 ? 80 : uri.getPort();
            String path = uri.getRawPath();
            if (path.isEmpty()) path = "/";
            if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
            var message =
                    new StringBuilder(request[0] + " " + path + " " + request[2] + "\r\n");
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon < 1) throw new IOException("Invalid header");
                String key = lines[i].substring(0, colon).toLowerCase(Locale.ROOT);
                if (!key.equals("connection") && !key.startsWith("proxy-"))
                    message.append(lines[i]).append("\r\n");
            }
            forward =
                    message.append("Connection: close\r\n\r\n").toString().getBytes(ISO_8859_1);
        }
        if (host == null || port < 1 || port > 65535)
            throw new IOException("Invalid authority");
        return new RelayRequest(ProxyProfile.normalizeHost(host), port, forward, false);
    }
}
