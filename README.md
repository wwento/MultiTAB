# ![MultiTAB](docs/media/banner.png)

MultiTAB adds folder tabs to Minecraft's multiplayer screen. You can also save a proxy profile on a server entry. Both the server-list ping and the game connection use that profile.

Download the JAR for your Minecraft version and loader from [Releases](https://github.com/wwento/MultiTAB/releases/latest) and put it in your client's `mods` folder. All builds use Java 25.

| Minecraft Java Edition | Fabric Loader | Forge |
| --- | --- | --- |
| 26.2 | 0.19.5 or newer | 65.1.7 or newer in 65.x |
| 26.3 | 0.19.5 or newer | 66.1.11 or newer in 66.x |

## Server folders

Use **+ Folder** above the server list, then pick the folder when adding or editing a server. Folders can be nested and pinned. Each tab counts the servers in its subfolders too. **All** always shows the full list.

Folder icons come from the game's item atlas, so they follow your resource pack. Search by item ID or by the item's name in your Minecraft language. Deleting a folder keeps its servers in **All** and moves its subfolders up one level.

## Proxy profiles

Open **Proxies** to create a profile. Paste a URI such as `socks5://user:password@proxy.example:1080`, or paste `host:port:user:password` and choose the protocol in the editor.

| Protocol | Optional credentials |
| --- | --- |
| SOCKS4a | User ID |
| SOCKS5 | Username and password |
| HTTP CONNECT | HTTP Basic credentials |
| HTTPS CONNECT | HTTP Basic credentials over TLS. The client verifies the proxy's certificate and hostname. |

**Check proxy** connects to Cloudflare's HTTPS trace endpoint. The TCP time is the time to reach the proxy. The flag shows the exit country when Cloudflare supplies one. A profile keeps the last 30 checks.

### What goes through the proxy?

The client resolves the proxy address locally and sends the Minecraft server's hostname through the tunnel. For a public hostname on the default port, it also looks up `_minecraft._tcp` through Cloudflare DNS over HTTPS using that profile. A missing or unreachable proxy stops the connection.

While connected, a local relay handles server resource packs, skins and supported account-service requests. Disconnecting restores the previous web route. Other mods can open their own sockets or send UDP traffic independently.

### What does the server-list ping measure?

The value beside a server measures the round trip from Minecraft Ping to Pong, after the status response arrives. If the status request times out, MultiTAB retries once with the plain hostname on the same route. This lets it reach servers that drop Forge's handshake suffix.

The active tab checks up to six entries at a time. Entries with the same address and profile share a pending request. Switching tabs cancels the old batch so late replies cannot update the new list. See [ServerPings](src/main/java/net/wwnpq/multitab/net/ServerPings.java).

## Saved data

Both loaders use the same two files. Copy both when moving your server list to another instance.

| File | Contents |
| --- | --- |
| `servers.dat` | Minecraft's server entries. MultiTAB stores the folder and profile IDs in the optional NBT fields `multitab_folder` and `multitab_proxy`. |
| `config/multitab.json` | Folders, icons, pins, proxy profiles and check history. **Proxy passwords are stored in plain text.** Keep this file private. |

Folder and profile names allow 24 Unicode code points. Server names allow 32.

## Source

The [shared client code](src/main/java/net/wwnpq/multitab) lives in the root Forge project. [Fabric](fabric) uses the same screens, networking code and resources, with its own entry point and server status adapter. The [network tests](src/test/java/net/wwnpq/multitab/net) exercise proxy negotiation, status pings and downloads against local servers.

## License

[PolyForm Noncommercial 1.0.0](LICENSE.txt). You can use, modify and share MultiTAB for noncommercial purposes. The [flag artwork](src/main/resources/META-INF/licenses/flag-icons.txt) comes from flag-icons. The Minecraft textures and glyphs in the project artwork are by Mojang.
