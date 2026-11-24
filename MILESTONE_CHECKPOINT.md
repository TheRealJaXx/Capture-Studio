# Capture Studio — Critical Development Checkpoint

**Milestone:** Baseline Verified Core (Pre-Ultimate Upgrade)

## Verified Core Capabilities at This Checkpoint
- **EULA & Legal Gate:** Accepted-state persistence (`EulaScreen`, `LegalTerms`).
- **Two Core Studio Modes:**
  - `Capture Studio Feed`: USB HDMI UVC Capture (`UvcCaptureEngine`, `MjpegPlayer` zero-allocation RGBX render loop), Full-Screen Camera fallback when no USB card is attached, Concurrent Dual-Camera PiP showing the opposite lens when no USB card is attached, Draggable/Pinchable PNG Overlay (`PngOverlay`, `OverlaySettingsSheet`), Dual-Channel Audio Mixer (`AudioCaptureEngine` + anti-feedback protection), and Wireless TCP/UDP Control & Audio Server (`ControlServer`, `AudioStreamer`).
  - `Capture Studio Remote`: NSD discovery & manual IP/PIN pairing (`ControlClient`), Dual hardware-style faders + 20Hz LED dBFS meters, UDP Low-Latency Audio Monitor (`RemoteAudioPlayer`, `RemoteAudioService`), and 2x3 Shortcut Deck (`ShortcutConfig`, `ButtonActionRegistry`).
- **Build & Tests:** Verified clean `compileDebugKotlin` and passing `ExampleUnitTest` + `ExampleRobolectricTest`.
