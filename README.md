<div align="center">

# AsteroidSync+

**A modern Android companion app & optional BLE Bridge companion suite for [AsteroidOS](https://asteroidos.org/) smartwatches.**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-orange.svg)](LICENSE)
[![Platform: Android 8–15](https://img.shields.io/badge/Android-8.0%20--%2015-3DDC84.svg)](#installing-the-phone-app)
[![AsteroidOS 2.1](https://img.shields.io/badge/AsteroidOS-2.1-FF6A00.svg)](#installing-the-watch-helper)

*Connect • Sync • Extend — 100% compatible with stock AsteroidOS, with zero system modifications required.*

</div>

---

## Screenshots

### AsteroidSync+ (Android Phone App)

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="240" alt="Home Screen"/><br/><sub><b>Home</b></sub></td>
    <td align="center"><img src="docs/screenshots/notifications.png" width="240" alt="Notifications"/><br/><sub><b>Notifications & Privacy Mode</b></sub></td>
    <td align="center"><img src="docs/screenshots/ble-bridge.png" width="240" alt="BLE Bridge"/><br/><sub><b>BLE Bridge & HTTP Proxy</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/watch-tools.png" width="240" alt="Watch Tools"/><br/><sub><b>Watch Tools</b></sub></td>
    <td align="center"><img src="docs/screenshots/store-hub.png" width="240" alt="Watch Store"/><br/><sub><b>Watch Store (USB & Wi-Fi)</b></sub></td>
    <td align="center"><img src="docs/screenshots/store-app-detail.png" width="240" alt="Watch Store App Detail"/><br/><sub><b>1-Tap Watch App Installer</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/settings.png" width="240" alt="Settings"/><br/><sub><b>Settings & Permissions</b></sub></td>
    <td align="center"><img src="docs/screenshots/connect.png" width="240" alt="Connect to Watch"/><br/><sub><b>AsteroidOS Watch Discovery</b></sub></td>
    <td align="center"></td>
  </tr>
</table>

### Phone Link (Optional Watch Companion App)

<table>
  <tr>
    <td align="center" width="240">
      <img src="docs/screenshots/phone-link-watch.png" width="210" alt="Phone Link Watch App"/>
    </td>
    <td>
      <b>Phone Link (<code>asteroid-phonelink</code>)</b> brings AsteroidSync+ controls straight to your wrist in a matching Solar Ember smoky-glass UI:
      <ul>
        <li><b>Live Phone Battery & Connection Status</b> synced over BLE</li>
        <li><b>Ring My Phone / Stop Ringing</b> — tap to ring your phone at full volume (even on silent), tap again to stop</li>
        <li><b>Toggle Phone DND</b> — mute or unmute your phone directly from your watch</li>
        <li>Powered by the lightweight <code>asteroid-linkd</code> BLE Bridge helper (<code>127.0.0.1:8765</code>)</li>
      </ul>
    </td>
  </tr>
</table>

---

## Features

### Works Out of the Box (Stock AsteroidOS — No Watch Changes Needed)
- **Rock-Solid BLE Reconnect:** Direct connect on tap, automatic Android GATT cache refresh on errors (`133`/`8`/`19`), MTU 517 negotiation with 512-byte safe chunking (fixes Android 13–15 Pixel disconnects), and `CompanionDeviceService` presence wake.
- **AsteroidOS-Only Watch Discovery:** Filters BLE scans to AsteroidOS watches so nearby Wear OS / fitness trackers don't clutter your device picker, with bundled watch models for 30+ AsteroidOS devices.
- **Smart Notifications:**
  - **Mute All** master toggle (pauses alerts without wiping per-app preferences)
  - **Mute When Phone Unlocked** (no wrist buzz while you're already looking at your phone)
  - **Per-App Privacy Mode** (`Full` → `Private` → `Off`) — hide message previews for sensitive apps while still getting alerted
  - Live app search filter, bulk `All Full / All Private / All Off` controls with confirmation, Quick Replies, and Notification History
- **Full Stock Sync:** Auto Time Sync, Open-Meteo Weather Sync (no API key required), Media Controls, Incoming Call Alerts, Silence Phone on Connect, Find My Watch, and BLE Watch Screenshots saved directly to your phone's Gallery.
- **Built-in Watch Store (USB-C ADB & Wi-Fi SSH):** Browse, install, update, and cleanly remove AsteroidOS watchfaces, watch apps, and plugins straight from your Android phone — **no PC required**! Includes automatic Watch App Backup & 1-tap Restore, SHA-256 verification, and community self-updating manifests ([submit your app](docs/STORE_SUBMISSION.md)).

### Help Guides
- [Enabling Notification Access on Android 13–15+ (Restricted Settings Guide)](docs/help/NOTIFICATION_ACCESS_GUIDE.md)
- [Connecting Your Watch to the Watch Store via USB Cable (ADB Mode)](docs/help/USB_ADB_STORE_GUIDE.md)

### Unlocked With Optional Watch Helper (`asteroid-linkd`)
Installing the tiny drop-in `asteroid-linkd` user daemon on your watch (zero AsteroidOS system files modified!) unlocks:
- **BLE HTTP Data Proxy (`127.0.0.1:8765/proxy`):** Let watch apps fetch weather, scores, album art, and APIs over Bluetooth while **watch Wi-Fi stays OFF** (dramatically improving watch battery life!). Uses always-on zlib compression + Fast Burst Mode.
- **Remote Phone Input (`POST 127.0.0.1:8765/input`):** Watch apps can request Wi-Fi passwords, API keys, or search terms on your phone — paste from your password manager or clipboard, open optional clickable `hint_url` links, and send straight back to the watch over BLE.
- **Phone Status Sync, Find My Phone (Tap-to-Stop), & Two-Way DND Sync** via **Phone Link (`asteroid-phonelink`)**.

### What Each Component Enables

This project has **three modular pieces** — you only need to install what you want:

1. **AsteroidSync+ (Phone App — Required):** Works 100% standalone with stock AsteroidOS.
2. **`asteroid-linkd` (Watch Background Helper — Optional):** Lightweight background service on the watch (no UI). Required for **BLE HTTP Data Proxy**, **Remote Phone Input**, and as the backend for **Phone Link**. Without it, AsteroidSync+ automatically runs in **Stock Mode** and all BLE Bridge features are unavailable.
3. **`asteroid-phonelink` (Phone Link Watch App — Optional, requires `asteroid-linkd`):** Adds the **Phone Link** app to your watch launcher for viewing live phone battery % and triggering **Ring My Phone / Stop Ringing** and **Toggle Phone DND** from your wrist. Without it, `asteroid-linkd`'s HTTP Proxy and Remote Phone Input still work for other watch apps — you just won't have the wrist UI for phone controls.

| Feature | Phone App Only *(Stock Mode)* | + `asteroid-linkd` *(Watch Helper)* | + `asteroid-phonelink` *(Watch App)* |
| :--- | :---: | :---: | :---: |
| Notifications, Quick Replies, Privacy Mode | ✅ | ✅ | ✅ |
| Time Sync, Weather Sync, Media Control | ✅ | ✅ | ✅ |
| Find My Watch, BLE Screenshots, Call Alerts, Custom Display Name | ✅ | ✅ | ✅ |
| BLE HTTP Data Proxy *(watch Wi-Fi OFF)* | ❌ | ✅ | ✅ |
| Remote Phone Input *(Passwords / API Keys)* | ❌ | ✅ | ✅ |
| Wrist UI: Live Phone Battery %, Ring My Phone, Toggle Phone DND | ❌ | ❌ *(backend only)* | ✅ |

---

## Installing the Phone App

### Option A — Directly on Your Phone (Easiest)
1. Download the latest **`AsteroidSyncPlus-vX.X.X.apk`** from the [Releases](../../releases) page on your Android phone (Android 8.0–15).
2. Tap the APK to install *(enable "Install unknown apps" if prompted)*.
3. Open **AsteroidSync+**, grant **Nearby Devices** and **Notification Access**, and tap **Scan for Watch** to connect to your AsteroidOS watch.

### Option B — Push from Windows / macOS / Linux via ADB
If you prefer installing from your PC with [Android Platform Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools) and USB Debugging enabled on your phone:
```powershell
adb install -r AsteroidSyncPlus-vX.X.X.apk
```

---

## Installing the Watch Helper

> **100% Drop-In / Drop-Out:** `asteroid-linkd` runs strictly in user space (`~/.local/bin/`) as a `systemd --user` service. It touches **zero** AsteroidOS system files or packages and runs alongside stock `asteroid-btsyncd`.

> **Before You Start (USB SSH):** On your watch, open **Settings → USB** and select **Developer Mode** (or **SSH**), then connect the watch to your PC via USB. The watch will appear at `192.168.2.15` (works out of the box on Windows 10/11, macOS, and Linux — Windows 10/11 already includes `ssh` and `scp` in PowerShell).

> **Architecture Note:** Pre-built release binaries are compiled for **ARMv7 (`armv7vehf-neon`)**, which covers most AsteroidOS 2.1 watches (TicWatch C2+/E/S/Pro, OPPO Watch 41mm, Huawei Watch, LG G Watch R/Urbane, Fossil Gen 4–6, etc.). For ARM64 watches, see [Building from Source](#building-from-source).

### 1. Install `asteroid-linkd` (BLE Bridge Helper)

Download `asteroid-linkd-armv7.tar.gz` from [Releases](../../releases), then open a terminal in your Downloads folder:

#### Linux / macOS
```bash
scp asteroid-linkd-armv7.tar.gz root@192.168.2.15:/tmp/
ssh root@192.168.2.15 '
  su - ceres -c "
    mkdir -p ~/.local/bin ~/.config/systemd/user
    tar -xzf /tmp/asteroid-linkd-armv7.tar.gz -C /tmp/
    mv /tmp/asteroid-linkd ~/.local/bin/asteroid-linkd
    chmod +x ~/.local/bin/asteroid-linkd
    mv /tmp/asteroid-linkd.service ~/.config/systemd/user/asteroid-linkd.service
    export XDG_RUNTIME_DIR=/run/user/1000
    systemctl --user daemon-reload
    systemctl --user enable --now asteroid-linkd.service
  "
  rm -f /tmp/asteroid-linkd-armv7.tar.gz
'
```

#### Windows (PowerShell)
```powershell
scp .\asteroid-linkd-armv7.tar.gz root@192.168.2.15:/tmp/
ssh root@192.168.2.15 "su - ceres -c 'mkdir -p ~/.local/bin ~/.config/systemd/user && tar -xzf /tmp/asteroid-linkd-armv7.tar.gz -C /tmp/ && mv /tmp/asteroid-linkd ~/.local/bin/asteroid-linkd && chmod +x ~/.local/bin/asteroid-linkd && mv /tmp/asteroid-linkd.service ~/.config/systemd/user/asteroid-linkd.service && export XDG_RUNTIME_DIR=/run/user/1000 && systemctl --user daemon-reload && systemctl --user enable --now asteroid-linkd.service' && rm -f /tmp/asteroid-linkd-armv7.tar.gz"
```

Reconnect your watch in **AsteroidSync+** — the home screen badge will automatically switch from **Stock Mode** to **Active**!

### 2. Optional: Install Phone Link Watch App (`asteroid-phonelink`)

Download `asteroid-phonelink-armv7.tar.gz` from [Releases](../../releases), then run:

#### Linux / macOS
```bash
scp asteroid-phonelink-armv7.tar.gz root@192.168.2.15:/tmp/
ssh root@192.168.2.15 '
  tar -xzf /tmp/asteroid-phonelink-armv7.tar.gz -C /tmp/
  mv /tmp/asteroid-phonelink /usr/bin/asteroid-phonelink
  chmod +x /usr/bin/asteroid-phonelink
  mv /tmp/asteroid-phonelink.desktop /usr/share/applications/asteroid-phonelink.desktop
  rm -f /tmp/asteroid-phonelink-armv7.tar.gz
'
```

#### Windows (PowerShell)
```powershell
scp .\asteroid-phonelink-armv7.tar.gz root@192.168.2.15:/tmp/
ssh root@192.168.2.15 "tar -xzf /tmp/asteroid-phonelink-armv7.tar.gz -C /tmp/ && mv /tmp/asteroid-phonelink /usr/bin/asteroid-phonelink && chmod +x /usr/bin/asteroid-phonelink && mv /tmp/asteroid-phonelink.desktop /usr/share/applications/asteroid-phonelink.desktop && rm -f /tmp/asteroid-phonelink-armv7.tar.gz"
```

### Uninstalling Watch Components

#### Linux / macOS
```bash
ssh root@192.168.2.15 '
  su - ceres -c "
    export XDG_RUNTIME_DIR=/run/user/1000
    systemctl --user disable --now asteroid-linkd.service 2>/dev/null || true
    rm -f ~/.config/systemd/user/asteroid-linkd.service ~/.local/bin/asteroid-linkd
    systemctl --user daemon-reload
  "
  rm -f /usr/bin/asteroid-phonelink /usr/share/applications/asteroid-phonelink.desktop
'
```

#### Windows (PowerShell)
```powershell
ssh root@192.168.2.15 "su - ceres -c 'export XDG_RUNTIME_DIR=/run/user/1000 && systemctl --user disable --now asteroid-linkd.service 2>/dev/null || true; rm -f ~/.config/systemd/user/asteroid-linkd.service ~/.local/bin/asteroid-linkd && systemctl --user daemon-reload' && rm -f /usr/bin/asteroid-phonelink /usr/share/applications/asteroid-phonelink.desktop"
```

---

## For Watch App Developers

Any AsteroidOS watch app can use the BLE HTTP Data Proxy or Remote Phone Input with plain HTTP calls to `http://127.0.0.1:8765` — no Bluetooth code required!  
See **[`docs/BRIDGE_API.md`](docs/BRIDGE_API.md)** for full endpoint docs and QML/JavaScript examples.

---

## Building from Source

### Android App (`phone/AsteroidSyncPlus`)
Requires JDK 17 and Android SDK (API 35):
```bash
cd phone/AsteroidSyncPlus
./gradlew assembleDebug
```
*(Or open `phone/AsteroidSyncPlus` directly in Android Studio.)*

### Watch Components (`watch/asteroid-linkd` & `watch/asteroid-phonelink`)
Requires the [AsteroidOS 2.1 SDK](https://asteroidos.org/wiki/building-apps/):
```bash
source /path/to/asteroid-sdk/environment-setup-armv7vehf-neon-oe-linux-gnueabi

# Build asteroid-linkd
cd watch/asteroid-linkd && mkdir -p build && cd build
cmake .. && make -j$(nproc)

# Build asteroid-phonelink
cd watch/asteroid-phonelink && mkdir -p build && cd build
cmake .. && make -j$(nproc)
```

---

## License

Licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE) for details.

---

<div align="center">
<sub>Built with ❤️ for the <a href="https://asteroidos.org/">AsteroidOS</a> community.<br/>
<i>Disclosure: This project was designed, directed, and hardware-tested on real devices with AI coding assistance (Google Antigravity).</i></sub>
</div>
