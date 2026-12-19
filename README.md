<p align="center">
  <img src="docs/logo.svg" alt="DashLink" width="420" />
</p>

<p align="center">
  <b>Bring Android Auto to car screens that only offer CarbitLink, EasyConnection or QDLink.</b><br />
  Free and open source. Connect by USB or your phone's hotspot.
</p>

DashLink runs on your Android phone, starts a local Android Auto head-unit session and connects it to a compatible car display. Touch input from the car display is routed back to Android Auto.

## Project status

**DashLink 2.3.0** adds the Connected Drive launcher icon, a refreshed home dashboard with Home / Diagnostics / Settings navigation, a launcher one-tap Connect shortcut, and USB-first / wireless-fallback connection handling. The proven Haima 8S USB, wireless, video and transport implementation is intentionally retained. Run Android CI and test on the Haima 8S before treating this as a stable release.

The Haima 8S compatibility work is documented in [HAIMA_8S_COMPATIBILITY.md](HAIMA_8S_COMPATIBILITY.md). Please report test results with the phone model, car model/year, connection method and diagnostic logs.

## What you need

- An Android 10 or newer phone with Android Auto
- A compatible car screen with CarbitLink, EasyConnection or QDLink
- A USB data cable, or your phone's hotspot

## Setup

The app guides you through the initial setup:

1. Allow the requested permissions.
2. Enable Android Auto developer mode.
3. Start Android Auto's head-unit server.
4. Tap **Connect to car**. DashLink checks for a compatible USB accessory first and starts wireless discovery when no wired connection is present. You can also use the **Connect** shortcut from the launcher app-shortcut menu.

## Troubleshooting

- **Android Auto needs a tap:** DashLink opens Android Auto's controls. Tap the three-dot menu and start the head-unit server. Android Auto does not expose a supported public API to start this server silently.
- **Black car display:** keep the car's phone-link screen open, check the USB data connection, and send DashLink diagnostic logs.
- **Charging only:** the cable or port is not carrying data. Try a known data cable and the car's dedicated USB data port.
- **Wireless discovery fails:** keep Wi-Fi enabled and confirm the car is connected to the phone's hotspot.

## Building

Requires JDK 17 and Android SDK platform/build tools 34.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Debug builds use the repository's shared debug signing key so test APKs can update one another. Release builds require a local, gitignored `keystore.properties`.

## Credits

DashLink preserves the upstream project lineage and licenses:

- [OtoBridge](https://github.com/Naz-All/OtoBridge), the immediate upstream project
- [AA Bridge](https://github.com/alimorgaan/AA-Bridge)
- [CarAALink](https://github.com/JObersi10/CarAALink)
- [aasdk](https://github.com/opencardev/aasdk), including the documented Android Auto certificate provenance

## License

GPL-3.0. See [LICENSE](LICENSE). DashLink is not affiliated with Google or the makers of CarbitLink or QDLink.
