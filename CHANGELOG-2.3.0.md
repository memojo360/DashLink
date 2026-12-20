# DashLink 2.3.0

## Added
- Simplified Connected Drive launcher icon with adaptive foreground, background and dedicated monochrome artwork.
- Home dashboard navigation for Home, Diagnostics and Settings.
- Launcher app shortcut: **Connect**.
- One-tap connection action: prefer a connected USB accessory; otherwise start wireless discovery.
- Existing USB attach handling and Android Auto server polling remain active.

## Reliability
- If Android Auto's head-unit server is stopped, DashLink opens Android Auto's controls. Android Auto exposes no supported public API to start that server silently.
- Existing Haima 8S USB, CarbitLink transport, video projection and protocol code is preserved.
- CI must pass and the 2.3.0 APK must be tested on the Haima 8S before release.
- Corrected Android vector drawable artwork now uses supported path geometry; this commit triggers a fresh CI build from the corrected branch head.
