# ILIYA VPN

Android VPN configuration manager and client project.

## Engine integration

Version 2.3 adds the official sing-box Android `libbox` dependency (1.14.7). The Android `VpnService` / TUN platform bridge and lifecycle integration are still under development; importing a profile does not yet start a VPN tunnel.

The app keeps the existing application ID and permanent release signing configuration so future signed releases can update the installed app.
