# Xray Android engine build

This branch now has an isolated CI job to build the Android AAR from the
LGPL-3.0-licensed upstream project
[2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite).

## What this step does

- Checks out the upstream source at its current `main` branch.
- Builds the gomobile Android binding for API 24+.
- Uploads `libv2ray.aar` as a short-lived GitHub Actions artifact.
- Does not publish a release and does not change the app's signing identity.

## What it does not do yet

The AAR is a build artifact only. It is not yet linked into the Android app,
and no Xray-backed `VpnService` has been wired to the app's profile lifecycle.
The existing sing-box service remains unchanged. A successful CI build would
prove only that the upstream Android binding can be produced; it would not
prove that a profile connects or that traffic is routed.

Before integration, the app needs a dedicated Xray service that owns the TUN
descriptor, starts/stops `CoreController`, handles lifecycle callbacks, and
keeps secrets out of logs. Only standard Xray configuration formats are in
scope. Traffic disguise, stealth transports, domain-fronting, key harvesting,
and network-restriction evasion are out of scope.

Upstream license: LGPL-3.0. Preserve the upstream license and notices when
redistributing the AAR or source.
