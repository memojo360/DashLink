 <p align="center">
  <img src="docs/logo.svg" alt="DashLink" width="420" />
</p>

<p align="center">
  <b>Bring Android Auto to car screens that support CarbitLink, EasyConnection or QDLink.</b><br />
  Free and open source. Connect by USB cable or your phone's hotspot.
</p>

<p align="center">
  English
</p>

DashLink is an Android application based on OtoBridge. It enables Android Auto on compatible car infotainment systems that may only offer CarbitLink (also known as EasyConnection) or QDLink phone mirroring.

DashLink runs on your Android phone, starts a local Android Auto session and forwards it to the car's display. Touch input from the car's touchscreen is relayed back to Android Auto.

The project includes compatibility improvements tested specifically with the **Haima 8S infotainment system**.

<p align="center">
  <img src="docs/screenshots/home.png" alt="DashLink home screen" height="420" />
</p>

## Status

**DashLink 2.2.0** is the first DashLink-branded release, built on the stable Haima 8S-compatible OtoBridge implementation.

The underlying connection and video-display functionality has been tested successfully on a Haima 8S. The 2.2.0 release introduces a new application identity, visual design, launcher icon and documentation while retaining the compatibility-critical implementation.

The project is under active development. Compatibility with other vehicles and head units has not necessarily been verified.

## Will it work in my car?

DashLink has been tested successfully with:

- **Haima 8S:** Android Auto connection and display functionality verified.

Other vehicles equipped with CarbitLink, EasyConnection or QDLink may also work, but compatibility depends on the head unit, its firmware and the connection method.

If you test DashLink in another vehicle, please [open an issue](../../issues) and include:

- Vehicle make, model and year
- Name of the phone-link application on the car screen
- Android phone model and Android version
- Whether you used USB or hotspot
- Whether the connection and touchscreen worked correctly

## What you need

- An Android 10 or newer phone with Android Auto.
- A compatible car infotainment system supporting CarbitLink, EasyConnection or QDLink.
- A USB data cable, or your phone's Wi-Fi hotspot.
- Android Auto developer mode enabled.

## Setup

DashLink guides you through the initial configuration.

1. Install DashLink on your Android phone.
2. Allow the requested permissions, including notifications, location and microphone access.
3. Enable Android Auto developer mode:
   - Open Android Auto settings.
   - Tap the Version entry 10 times.
4. Start Android Auto's head unit server:
   - Open Android Auto settings.
   - Tap the three-dot menu.
   - Select **Start head unit server**.
5. Connect your phone to the car.

### USB connection

- Connect your phone to the car's USB data port.
- Keep the car's infotainment system on its phone-link screen.
- Select DashLink when Android asks which application should handle the connection.
- Select **Always** if you want to use DashLink by default.

###
