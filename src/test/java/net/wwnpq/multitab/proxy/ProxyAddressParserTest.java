package net.wwnpq.multitab.proxy;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class ProxyAddressParserTest {
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "socks5://alex:pass@[::1]|SOCKS5|::1|1080|alex|pass",
                "https://[::1]/|HTTPS|::1|443|''|''",
                "https://alex:s3cret@edge.example:9443|HTTPS|edge.example|9443|alex|s3cret",
                "http://alex:p%40ss%3A1@edge.example:8000|HTTP|edge.example|8000|alex|p@ss:1",
                "socks5h://a:b+c@[::1]:9050|SOCKS5|::1|9050|a|b+c",
                "socks4a://alex@edge.example|SOCKS4A|edge.example|1080|alex|''",
                "127.0.0.1:8000:alex:p:ss|HTTP|127.0.0.1|8000|alex|p:ss",
                "edge.example:8000@alex:password|HTTP|edge.example|8000|alex|password",
                "edge.example:8000:alex:p@ss|HTTP|edge.example|8000|alex|p@ss",
                "alex:password@edge.example:8000|HTTP|edge.example|8000|alex|password",
                "alex:pw:edge.example:8000|HTTP|edge.example|8000|alex|pw",
                "edge.example:8080|HTTP|edge.example|8080|''|''",
                "https://edge.example/|HTTPS|edge.example|443|''|''"
            })
    void completeInput(
            String value, ProxyProtocol proto, String host, int port, String user, String pass) {
        assertTrue(ProxyAddressParser.looksLikeAddress(value));
        var parsed = ProxyAddressParser.parse(value, ProxyProtocol.HTTP);
        assertEquals(proto, parsed.protocol());
        assertEquals(host, parsed.host());
        assertEquals(port, parsed.port());
        assertEquals(user, parsed.user());
        assertEquals(pass, parsed.password());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ftp://a:b@host:80",
                "socks5://alex@host:1080",
                "http://host:99999",
                "https://host:80/private",
                "bad://host",
                "http://a:p%ZZ@host:80"
            })
    void invalid(String value) {
        var error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> ProxyAddressParser.parse(value, ProxyProtocol.HTTP));
        assertEquals("import", error.getMessage());
    }
}
