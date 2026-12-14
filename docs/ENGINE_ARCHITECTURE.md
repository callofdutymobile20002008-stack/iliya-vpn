# Engine architecture

This branch is based on the latest 2.5.0 development line, not the older default branch.

## Separation

- UI and profile storage must not depend on a specific protocol engine.
- `ProfileFormat` performs conservative format identification only.
- Each `VpnEngine` implementation owns validation, startup, shutdown, and native state callbacks.
- A successful start request is not proof of connectivity. The UI may show Connected only after an engine callback confirms it.

## Engine plan

1. Xray backend for standard supported Xray profiles.
2. Existing sing-box backend for native sing-box JSON.
3. Dedicated WireGuard backend for standard WireGuard profiles.

No profile should be silently converted between incompatible JSON schemas. Unsupported formats must produce an explicit error.

## Security and reliability

- Never log UUIDs, passwords, private keys, or full profile text.
- Store profile files in app-private storage.
- Keep upstream license notices and source attribution.
- Do not implement traffic disguise, stealth transport, domain-fronting, automated key harvesting, or network-restriction evasion.
