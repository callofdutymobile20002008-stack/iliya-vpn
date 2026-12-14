# ILIYA VPN 2.5.0 — upgrade plan

This release line preserves the installed Android package identity: `com.iliya.vpn`.
It increments the version to `2.5.0` / versionCode `13` and must use the existing permanent release keystore.

## Supported scope
- Standard VPN profile import and management.
- QR and subscription support, after implementation and testing.
- Standard sing-box protocol support.
- Manual import of Cloudflare-issued WARP/WireGuard configuration supplied by the account owner.

## Cloudflare configuration safety
The app will not scrape public key pools, harvest account credentials, or implement stealth traffic obfuscation, domain fronting, or restriction-evasion features. Cloudflare-issued configuration and keys should be obtained through Cloudflare's own supported account/app flow and imported by the user.

## Release gate
A successful CI build and APK signature check do not prove that the VPN connects. Device testing is required for install-over-update, profile parsing, VPN permission, DNS/routing, and real connectivity.
