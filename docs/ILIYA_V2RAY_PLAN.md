# ILIYA V2RAY

A new Android V2Ray-style client track inside the existing ILIYA VPN repository.

## Scope

This branch is a clean, separate development track. It does not modify the existing `main` branch or replace the published ILIYA VPN releases.

The application is a client built with its own UI, configuration management, Android VPN service integration, and diagnostics. It uses maintained, openly licensed protocol engines rather than attempting to reimplement cryptographic transports from scratch.

## Initial supported formats

- Standard VLESS and VMess share links/configurations supported by the selected engine
- Standard Trojan and Shadowsocks configurations supported by the selected engine
- Standard sing-box JSON configurations, subject to explicit validation
- WireGuard profiles as a separately integrated VPN backend

## Planned milestones

1. Audit the current Android app, Gradle setup, signing workflow, and minimum Android version.
2. Define a backend interface so protocol engines remain isolated from UI code.
3. Add a standard Xray-compatible backend for supported configurations.
4. Keep the existing sing-box backend isolated and preserve its configuration validation.
5. Add import/export, QR scanning, profile naming, and multi-profile management.
6. Integrate Android VpnService lifecycle, permission handling, reconnect, and clear connection diagnostics.
7. Add automated format/validation tests and build a signed APK using the repository's existing signing secrets.

## Compatibility and release rules

- Keep the existing `applicationId` and permanent release signing configuration when producing an update to the existing installed app.
- Increment `versionCode` for every installable release.
- Do not claim a profile connects until it has been tested with a compatible, authorized server.
- Keep secrets, private keys, and signing credentials out of source control.
- Preserve required upstream license notices and attribution for every third-party component.

## Out of scope

This client track does not implement traffic disguise, stealth transport, domain-fronting, automated key harvesting, or mechanisms intended to evade network restrictions.