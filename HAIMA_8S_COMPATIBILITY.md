# Haima 8S experimental compatibility branch

Target test combination: Haima 8S head unit and Samsung Galaxy S25 FE (SM-S731B).

## First-pass changes

- H.264 SPS/PPS-only Annex-B payloads are submitted to Android MediaCodec with `BUFFER_FLAG_CODEC_CONFIG`; picture access units retain normal frame flags.
- Decoder input buffers are checked for capacity. Oversized payloads are dropped with a diagnostic instead of overflowing the input buffer.
- An acquired input slot is returned or queued on error paths so the asynchronous decoder input pool does not silently shrink.
- Decoder startup, output format changes, codec errors, and codec-configuration submission are logged.
- A built-in **Haima 8S (safe baseline)** profile is available under Settings → Car profiles. It starts with automatic orientation/resolution, 30 fps, 6 Mbps target bitrate, automatic DPI, FIT scaling, phone-direct audio, and the existing 720p downscale option. This is a conservative test profile, not a confirmed optimum.

## First vehicle test

1. Install the debug APK over the previous OtoBridge debug build. The repository's committed debug keystore is intended to keep debug APK signatures consistent.
2. Open Settings → Car profiles → Haima 8S (safe baseline) → Load.
3. Reconnect USB and start Android Auto from the head unit.
4. Note whether the head unit displays Android Auto, stays black, or freezes on its first frame.
5. Export the OtoBridge diagnostic log immediately after the test.

Useful log entries include `decoder started`, `submitted H.264 codec configuration`, `decoder output format`, `decoder error`, and `oversized H.264 input`.

## Limitations

This is an experimental first pass. A successful build does not prove compatibility. The exact video format and decoder behavior negotiated by this particular head unit must be validated in a live vehicle test. If the screen remains black, the next useful evidence is the exported OtoBridge log plus the negotiated video dimensions and codec-config/frame sizes.
