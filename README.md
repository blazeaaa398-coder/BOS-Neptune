# BOS Discord Privacy Patches

Privacy-only fork of [Neptune Patches](https://github.com/skmedix/Neptune-Patches) v1.22.3
(GPL-3.0), patched in with **[Morphe](https://morphe.software)**. Every feature patch, the
bootstrap.js runtime, the extensions and the settings UI were removed from the source, not
merely disabled. What remains is exactly six patches for Discord **358.15 - Stable** (the
original APKM, versionCode 358015):

| Patch | Default | What it does |
| --- | --- | --- |
| Disable analytics | on | Stops Discord's usage tracking and the analytics events it uploads (Hermes bundle stubs) |
| Disable crash reporting | on | Stops crash reports, screenshots and system logs from being sent to Sentry |
| Disable telemetry and touch logging | on | Stops performance tracking, per-screen smoothness stats and records of what you tap |
| Disable advertising identifiers | on | Stops Discord and AppsFlyer from reading your Google advertising ID |
| Disable install attribution | on | Stops AppsFlyer from tracking how you installed the app |
| Custom branding | off | Installs the patched app as **Discord BOS** (`com.discord.neptune`) next to stock Discord |

Hidden helpers the privacy patches depend on: a guard that refuses any Discord build whose
JavaScript bundle is not the pinned original 358.15 bundle, a pin that keeps Discord on its
packaged JS bundle instead of an over-the-air one, and a clearer passkey error message.

## Warnings, read before patching

- **Modified client.** Discord's policy bans modifying the client for any reason. Using this
  can get the account suspended or terminated. There is no safe harbor; you accept that risk.
- **Passkeys and security keys will not work** in the patched app, because it is not signed
  with Discord's certificate. Log in with an authenticator app, SMS or a backup code.
- **Background push may not arrive**, especially in the side-by-side clone. Keep stock
  Discord installed for push and passkeys, and roll back by uninstalling the clone.
- **Exact version only.** Discord 358.15 - Stable APKM. Do not patch 359.24 or any other
  build with this bundle; the guard refuses a different JS bundle. Discord ships roughly
  weekly, so this fork needs a re-audit and re-pin per Discord release or it ages out.
- Without **Custom branding**, the patched app replaces stock Discord and installing it
  requires uninstalling stock first, which deletes its local data. Enabling Custom branding
  is the recommended test route: stock stays untouched.

## Install

This source is normally consumed through the BOS All Patches bundle. Standalone: import
`patches-<version>.mpp` from [Releases](https://github.com/blazeaaa398-coder/BOS-Neptune/releases)
under **Sources → + → Local** in Morphe Manager, pick the original Discord 358.15 APKM
(APKMirror's full APKM has all architectures; APKPure/Uptodown files may lack the splits your
phone needs), keep the five privacy patches on, and enable **Custom branding** to install
Discord BOS beside stock Discord.

## Provenance

Forked from Neptune Patches v1.22.3 by skmedix (itself descended from Venus Patches by
VenusIsJaded), GPL-3.0, see [LICENSE](LICENSE) and [NOTICE](NOTICE). The privacy stubs,
Hermes target pins, name mapping, branding patch and build logic are upstream code; this fork
only removes code and changes defaults and wording. Not affiliated with or endorsed by
Discord Inc. Discord is a trademark of Discord Inc.
