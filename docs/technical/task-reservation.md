# Distributed task reservation lab — v0.4.0-alpha (build 12)

![Pair-scoped task reservation](../diagrams/task-reservation.svg)

## Try it

Pair two devices bilaterally. In the dashboard open Connection & synchronization. Enable provider overlap, reconcile signed synthetic deltas and Test task reservation on both devices; select availability independently. Start the listener on one and connect from the other. The result indicates local owner, peer owner or deferred. No actual task is executed; the reservation is released at session end.

## Wire contract SCS4

SCS4 magic 0x53435334 is selected explicitly; SCS1 overlap and SCS3 reconciliation remain independent modes. Pinned mutual TLS, matching provider, common synthetic item, persistent epoch and bounded delta reconciliation must all succeed first. No remote command, credential, provider account or stream URL. A fixed synthetic ScopedLookup in namespace mesh-lab-task derives its exact task ID from the pair scope.

- Each peer independently writes the 32-byte task ID and availability byte (0/1), client first, listener second. Wrong task or malformed flag fails closed. If neither eligible, defer. If one eligible, choose that root fingerprint; if both eligible, choose lexicographically smaller root fingerprint. Each side derives the same owner without a remotely assigned arbitrary task.
- Client contributes a random UUID as two big-endian 64-bit words. Both peers independently attempt the same scoped reservation with that owner and claim ID in their local lease table. Capacity/busy denies, no overwrite. Local monotonic 15-second TTL; remote clocks are not trusted. Each peer sends one vote byte 0/1, client first. Only two yes votes and unexpired local lease indicate agreement; otherwise defer. The lease is released in a finally block on success or failure, and expiry is a backstop. No work begins after returning from this one-shot test.
- Check current peer, selected scope, socket cancellation and trust throughout. No background listener or automatic task execution. A remote claim is merely optimization; no global distributed lock, no exactly-once calls, no cross-pair identity equivalence. Partition, process death or conflicting peer requests may cause duplicate work in future real orchestration. Future production execution needs separately reviewed shared task identity, capability negotiation, quota enforcement, fencing, result acknowledgment and recovery.

## Verification

JVM tests exercise deterministic owner selection, independent availability, both unavailable, competing local lease and exact release. Android TLS instrumentation adds two eligible peers, one eligible, both unavailable and wrong provider. Physical two-device verification remains outstanding. The same language-neutral byte framing and monotonic semantics can be implemented on future iOS, Windows, webOS and Tizen adapters. No claim of platform support yet.
