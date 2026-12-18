# Submitting an App, Watchface, or Plugin to the AsteroidSync+ Watch Store

The **AsteroidSync+ Watch Store** lets AsteroidOS users install, update, and remove watch apps, watchfaces, and plugins straight from their Android phone (via USB-C ADB Mode or Wi-Fi SSH) — with **zero Android app updates required**.

## Self-Updating External Manifest (`asteroid-app.json`)

External developers don't need to open a PR every time they release a new version!

1. Add a self-contained **`asteroid-app.json`** file to your own GitHub repository:

```json
{
  "id": "my-watch-app",
  "type": "app",
  "category": "tools",
  "name": "My Watch App",
  "author": "YourGitHubName",
  "license": "GPL-3.0",
  "source_url": "https://github.com/YourGitHubName/MyWatchApp",
  "version": "v1.0.0",
  "size_kb": 64,
  "requires_bridge": true,
  "icon": "https://raw.githubusercontent.com/YourGitHubName/MyWatchApp/main/screenshots/icon.png",
  "description": "Short, clear description of what your watch app does.",
  "changelog": "Initial release.",
  "screenshots": [
    "https://raw.githubusercontent.com/YourGitHubName/MyWatchApp/main/screenshots/shot1.png"
  ],
  "arch": {
    "armv7l": {
      "url": "https://github.com/YourGitHubName/MyWatchApp/releases/download/v1.0.0/my-watch-app-armv7.tar.gz",
      "sha256": "<optional-sha256-of-tarball>"
    }
  },
  "install": {
    "check_path": "/usr/bin/my-watch-app",
    "systemd_user_service": "",
    "files": [
      { "src": "my-watch-app", "dest": "/usr/bin/my-watch-app", "chmod": "755" },
      { "src": "my-watch-app.desktop", "dest": "/usr/share/applications/my-watch-app.desktop", "chmod": "644" }
    ]
  }
}
```

2. Open **one** Pull Request adding a 2-line pointer to `catalog.json` in `KeyDouCom/AsteroidSyncPlus`:

```json
{
  "id": "my-watch-app",
  "manifest_url": "https://raw.githubusercontent.com/YourGitHubName/MyWatchApp/main/asteroid-app.json"
}
```

Whenever you release a new version, just update `asteroid-app.json` in your own repo — **AsteroidSync+** automatically picks up the new version, changelog, screenshots, and download link!

## Supported Types & Categories
- **`type: "app"`** → `daily`, `games`, `health`, `remotes`, `tools`
- **`type: "plugin"`** → `drawers`, `helpers`, `modules`, `themes`
- **`type: "watchface"`** → `analog`, `artistic`, `pop_culture`, `digital`, `hybrid`, `luxury`, `retro`, `seasonal`, `sports` *(use `"any"` in `"arch"` for pure QML watchfaces/drawers!)*

> **Multi-category support:** You can list more than one category using a comma-separated string (`"category": "retro, pop_culture"`) or an array (`"categories": ["retro", "pop_culture"]`), and your item will appear under all matching categories automatically!
>
> **Optional `"icon"` field:** Add an `"icon"` URL (`192×192` transparent circular PNG recommended) for a dedicated store icon — if omitted, the Store automatically falls back to `screenshots[0]`.
>
> **Asset folders & multiple items in 1 repo:** `install.files` supports both single files and directories (e.g. a watchface's `watchfaces-img/<name>` folder, automatically installed & cleanly removed on uninstall). You can also host multiple apps or watchfaces in a single GitHub repository by giving each its own `.json` manifest file and `manifest_url` entry in `catalog.json`.

## Requirements
- All URLs (`manifest_url`, `icon`, `screenshots`, `arch.*.url`) must be HTTPS on `github.com` or `raw.githubusercontent.com`.
- Pure drop-in/drop-out only — never modify stock AsteroidOS system files or packages.
