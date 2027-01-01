# TrispyCheats MultiApp

An independently maintained Android virtual-space app by **TrispyCheats**.

Telegram channel: https://t.me/TrispyCheats

## What this fork includes

- A simple app list with an Add Apps flow and numbered virtual spaces.
- A helper APK used by the virtual runtime.
- TrispyCheats branding and a dedicated helper label.
- Crash and diagnostic logs for app-install and launch failures.
- A local DNS domain blocker with editable block and allow lists, common ad/tracker rules, common public IPv4 resolver interception, and blocked-request statistics.
- Remember Me login and a logout control.
- A reduced-motion performance setting for the MultiApp interface.

## Build

The Android APK is built by GitHub Actions:

1. Open the repository's **Actions** tab.
2. Select the latest **Build Android APK** run.
3. Download the `TrispyCheats-MultiApp-debug` artifact and extract the APK.

The helper APK is rebuilt before the host APK so that the embedded helper matches the current source.

## Runtime and upstream notices

This is a modified fork of the MultiApp / OpenSDK virtual-app runtime originally published by WaxMoon. The project uses the upstream AGPL-3.0-licensed components; their required license and copyright notices must remain available with redistributed builds. The internal `org.waxmoon.*` package identifiers and shared runtime identity are retained for compatibility with that engine. They are implementation identifiers, not the app's user-facing brand.

This fork does not include the upstream Google Play promotional shortcut or helper launcher redirect. The helper's launcher activity is disabled; it is used only for the internal provider handshake.

## Domain blocker limitations

The DNS blocker is a local VPN-based filter. It filters IPv4 UDP DNS and captures several common public IPv4 resolver addresses. It does not provide a full-device firewall: IPv6 resolvers, other encrypted-DNS providers, and direct-IP connections may bypass its domain rules. Android permits only one active VPN at a time.

## License

See [LICENSE](LICENSE) for the AGPL-3.0 license text. Retain the applicable upstream notices when modifying or redistributing this fork.
