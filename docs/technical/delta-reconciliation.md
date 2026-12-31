# Incremental delta reconciliation — v0.3.4-alpha (build 11)

![Merkle page reconciliation](../diagrams/delta-reconciliation.svg)

## Try it

Pair and select the peer on both devices, enable synthetic provider overlap and Reconcile signed synthetic deltas, then run one LAN listener and connect. Eight fixed fictional observations for the same common item (eight locale lookups) are offered in each direction. First run: 8 sent and 8 received. Same UTC day, same epoch, after completion: 0 sent, 0 received, 8 skipped and equal Merkle root. Interrupt after some receipts and reconnect: only missing events transfer. A later day produces new signed event IDs. No real provider data, no production Core API, no new catalog rows.

## Wire version SCS3

Magic 0x53435333 signals this mode. Mutual key-pinned TLS, [provider/item overlap](scope-negotiation.md), and [persistent pair epoch](../history/lab-delta-exchange.md) must succeed first. Older SCS2 lab peers are incompatible; no downgrade. Epoch key storage stays compatible.

One page per sender, client first then listener. All integers unsigned big-endian.

1. Sender constructs at most 16 unique event IDs from currently eligible signed observations. Sort ascending lowercase hex (same as lexicographic unsigned raw bytes). Write count (one byte, 0–16) and Merkle root (32 bytes).
2. Merkle hash follows RFC 9162 tree hash using SHA-256 on raw binary event IDs: empty = SHA256(empty); leaf = SHA256(0x00 || ID); node = SHA256(0x01 || leftHash || rightHash). Split a non-power-of-two tree at the largest power of two strictly less than its size. Reject malformed or duplicate IDs.
3. Receiver loads at most 16 scoped receipt IDs for the exact trusted origin, after expiry cleanup. If count and root match, send byte 0; no inventory or records follow. Otherwise send byte 1; sender returns exactly count 32-byte IDs in canonical order. Verify uniqueness, ordering and root before proceeding. A larger local receipt set disables equality shortcut.
4. Receiver checks exact event receipts under the same peer/provider/item/epoch scope and requests missing indices via a 16-bit mask (bit 0 = first ID); bits beyond count are invalid. No catalog inventory or arbitrary lookup is sent.
5. For each requested index in ascending order, sender writes length (2 bytes, 1..2048) plus signed record. Receiver checks exact offered event ID, scope, signer, signature, current authorization and fixed local eligible lookup before journal admission. Return accepted/duplicate byte (1/2) and exact 32-byte event ID only after journal commit. Malformed input, invalid signature, denied scope, expiry, full journal, timeout or wrong receipt terminates the exchange.
6. Reverse directions. Root and receipts are transport optimization only; a trusted peer can misreport them, so they never authorize data application or removal from a Core queue.

## Checkpoint semantics

The existing inbound journal is the durable per-peer, per-scope resume checkpoint. Each accepted event commits independently, so interruption after commit but before the network receipt does not cause a second payload transfer after reconnect. Deliberate discard and expired payloads retain replay receipts until signed expiry; they are not false evidence of available metadata. A newer event supersedes the older slot. No scalar remote high-water mark, no outbound persistent cursor, no Merkle tree over the entire catalog, and no global blockchain. Larger multi-page reconciliation and production revision-aware outbound cursors require further work. Keep synthetic lab storage/key lifecycle separate from Core.

## Verification and interoperability

Unit tests cover canonical roots, bounds, tampered root, invalid request mask, interruption after local commit, missing-only resume and equal-root fast path. Android instrumentation exercises real pinned TLS and encrypted journal reopen, eight records followed by zero transfers, mismatched provider, no overlap, and mismatched epoch. Physical device acceptance and independent cross-language implementation remain pending. Protocol uses explicit portable integer/byte fields; the current signed record uses the documented JVM modified UTF-8 codec. No platform-specific API is required by reconciliation semantics.

Reference: [RFC 9162 tree hash](https://www.rfc-editor.org/rfc/rfc9162.html#name-merkle-tree).
