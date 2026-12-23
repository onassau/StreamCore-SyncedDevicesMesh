# Local endpoint discovery — v0.3.1-alpha (build 8)

![Discovery and authentication](diagrams/lan-discovery.svg)

DNS-SD/mDNS supplies untrusted location hints, not identity or authorization. The wire TLS and trust policy remain unchanged. No catalog data is sent.

## Workflow

1. Pair both devices and exchange signed v2 invitations in both directions. Select the local Wi-Fi/Ethernet interface and the other trusted peer on each.
2. On A, explicitly enable temporary endpoint advertisement and start the one-shot listener (45 seconds maximum accept window).
3. On B, select Find nearby endpoints (20-second scan). Select an unverified IPv4/port or type the address manually.
4. Connect and verify against the exact delegated transport key of the selected trusted peer using TLS 1.3. A wrong or revoked peer fails.
5. The advertisement is withdrawn on completion or cancellation; the scan stops on completion, cancellation or leaving the panel. Completed scan results expire from the panel after 20 seconds. Manual connection remains available.

## Privacy and platform boundaries

- Service type `_scmesh._tcp.`, per-listener random `scm-<16 hex>` instance name, no TXT attributes. No stable app device ID, fingerprint, household, provider DNS hostname or inventory in advertisements. Local observers may still learn that a service exists, its port/address and OS-level DNS-SD hostname information.
- No raw multicast socket, extra Android permission, LAN-wide IP sweep, internet registry or automatic connection. Android API 29 NSD is OS-managed rather than bound to a specific network; only private same-subnet IPv4 hints on the selected current Wi-Fi/Ethernet interface are admitted. Actual connections independently recheck that interface and TLS pins.
- Maximum 16 distinct discovery names/serial resolution attempts; late callbacks ignored; no stored discovery history. Failed or unavailable discovery never weakens manual transport security. A stale/forged hint can only cause a failed attempt or reach the selected pinned peer.
- DNS-SD is an optional replaceable discovery adapter: iOS, Windows, webOS and Tizen may discover equivalent services or use manual addresses, subject to their own OS permissions and implementation/conformance tests. No Android-specific peer wire payload added.

## Acceptance

Unit tests reject invalid names/types/ports, public, loopback, broadcast and off-subnet hints. Two physical devices must verify successful discovery, manual fallback, wrong-peer rejection, stop/background cancellation, no announcement without opt-in, expiry, and Wi-Fi client isolation. Inspect LAN announcements for absence of app identity/provider fields. Physical tests are not yet completed.

Reference: [Android NsdManager](https://developer.android.com/reference/android/net/nsd/NsdManager).
