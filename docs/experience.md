# Synced Devices Mesh — onboarding and dashboard

The Metadata Companion is the design reference. Mesh v0.4.0-alpha reuses its native Material 3 palette, header geometry (42 dp brand logo), 20 dp safe-area margins, five progress segments, 18 dp information cards, 16 dp expandable dashboard sections, fixed bottom navigation and 48 dp interactive controls. System, light and dark modes persist in app-private preferences; onboarding progress survives recreation/relaunch. No dependency on the Companion APK, shared preferences or service. Existing Mesh logo is retained.

<table><tr>
<td align="center"><img src="images/welcome.webp" alt="Welcome step about sharing knowledge" width="200"><br><sub>What it does</sub></td>
<td align="center"><img src="images/pairing.webp" alt="Pairing with fingerprint and QR code" width="200"><br><sub>Pair your devices</sub></td>
<td align="center"><img src="images/sharing.webp" alt="Step that explains what is shared" width="200"><br><sub>What is shared</sub></td>
<td align="center"><img src="images/dashboard.webp" alt="Dashboard with trusted devices" width="200"><br><sub>Dashboard</sub></td>
</tr></table>

Real app screens at v0.5.0-alpha with fictional devices.

## Five steps

1. Shared knowledge, delta synchronization and future task coordination.
2. Pair trusted devices using the existing signed QR or paste/review workflow. Full fingerprint and household confirmation remain required; skip never grants trust.
3. Explain exact provider and local item overlap, Core ownership and encrypted transfer.
4. Open StreamCore if installed; show actual readiness. No claim that host IPC is already available.
5. Review readiness and continue to the dashboard.

Dashboard sections: devices and pairing (including revocation), local connection and synchronization tests, synthetic knowledge exchange, preferences (theme and repeat onboarding), about/diagnostics. Collapsing the LAN panel cancels its existing foreground-session resources. The existing diagnostic test panels and camera/QR helper labels are still English; onboarding, pairing and dashboard chrome support Dutch and English based on device language. No automatic network action or permission request in onboarding. Android camera remains optional and Core is not required for Mesh's synthetic test.

## Verification

Android Compose smoke test traverses all five steps, checks dashboard and restarts the activity to verify persisted progress. Existing cryptographic, trust and LAN regression checks remain required. Physical layout and device acceptance still pending.
