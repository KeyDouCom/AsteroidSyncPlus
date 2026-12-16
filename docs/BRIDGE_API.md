# AsteroidSync+ BLE Bridge Developer API (`127.0.0.1:8765`)

Any AsteroidOS watch app (QML, C++, Python, or shell) can use **AsteroidSync+**'s phone bridge through the local loopback HTTP server exposed by `asteroid-linkd` at **`http://127.0.0.1:8765`**.

- **Zero BLE or D-Bus code required** in your watch app.
- **Works completely without watch Wi-Fi** (data travels over encrypted BLE through the user's phone).
- **Graceful fallback:** If `asteroid-linkd` is not installed (`HTTP 0` / connection refused) or the phone is disconnected (`HTTP 503`), your watch app can fall back cleanly to Wi-Fi or on-watch input.

---

## 1. Check Bridge Status
```http
GET http://127.0.0.1:8765/status
```
**Response (`200 OK`):**
```json
{
  "connected": true,
  "phone_battery": 84,
  "charging": false
}
```

---

## 2. BLE HTTP Data Proxy (Fetch Web Data Without Watch Wi-Fi)
```http
GET http://127.0.0.1:8765/proxy?url=<URL_ENCODED_HTTPS_URL>
```
- Responses are automatically zlib-compressed over BLE (Fast Burst mode) and decompressed transparently before being returned to your watch app.
- Supports up to **512 KB** uncompressed response bodies with a **25-second** timeout.

### Drop-In QML Example (Auto-Fallback When Wi-Fi Is Off)
```javascript
function httpGetJson(url, onSuccess, onError, viaProxy) {
    var xhr = new XMLHttpRequest()
    xhr.onreadystatechange = function() {
        if (xhr.readyState === XMLHttpRequest.DONE) {
            if (xhr.status >= 200 && xhr.status < 300) {
                onSuccess(JSON.parse(xhr.responseText))
            } else if (!viaProxy && xhr.status === 0) {
                // Automatic BLE Bridge fallback when watch Wi-Fi is off
                httpGetJson(
                    "http://127.0.0.1:8765/proxy?url=" + encodeURIComponent(url),
                    onSuccess,
                    onError,
                    true
                )
            } else {
                onError("HTTP " + xhr.status)
            }
        }
    }
    xhr.open("GET", url)
    xhr.send()
}
```

---

## 3. Remote Phone Input (Passwords, API Keys, URLs, Text)
```http
POST http://127.0.0.1:8765/input
Content-Type: application/json
```
**Request Body:**
```json
{
  "app": "Home Assistant",
  "title": "Long-Lived Access Token",
  "hint": "Profile → Security → Long-Lived Access Tokens",
  "hint_url": "https://my.home-assistant.io/redirect/profile/",
  "hint_link_label": "Open Home Assistant Profile",
  "secret": true
}
```

| Field | Required | Description |
|---|---|---|
| `app` | Yes | Your watch app's display name (shown on phone notification & sheet). |
| `title` | Yes | What you are asking for (e.g. `"Password for HomeWiFi"`, `"API Key"`). |
| `hint` | No | Helpful instructions shown under the title. |
| `hint_url` | No | Optional `https://` URL rendered as a clickable pill so the user can open a dashboard/guide while the input sheet stays open. |
| `hint_link_label` | No | Custom button label for `hint_url` (defaults to `"Open Setup Link"`). |
| `secret` | No | `true` masks the input initially (user can toggle Eye icon), shows a `Secret • Not Saved` badge, and never logs/persists the value on the phone. Defaults to `false`. |

**Behavior:**
- **Timeout:** 5 minutes (300s) so the user can freely switch to a browser or password manager and come back.
- **Auto-cancel:** If your watch app aborts the `XMLHttpRequest` / closes the socket, `asteroid-linkd` automatically sends `input_cancel` to dismiss the phone notification and input sheet.

**Responses:**
- `200 OK` (Submitted): `{"status": "ok", "value": "user-entered-text"}`
- `200 OK` (Cancelled on phone): `{"status": "cancelled", "value": ""}`
- `503 Service Unavailable`: Phone not connected (fall back to on-watch keyboard).
- `504 Gateway Timeout`: Timed out after 5 minutes.

### Drop-In QML Example
```javascript
var xhr = new XMLHttpRequest()
xhr.onreadystatechange = function() {
    if (xhr.readyState === XMLHttpRequest.DONE) {
        if (xhr.status === 200) {
            var res = JSON.parse(xhr.responseText)
            if (res.status === "ok") {
                saveToken(res.value)
            }
        } else {
            openFallbackWatchKeyboard()
        }
    }
}
xhr.open("POST", "http://127.0.0.1:8765/input")
xhr.setRequestHeader("Content-Type", "application/json")
xhr.send(JSON.stringify({
    app: "My Watch App",
    title: "API Key",
    hint: "Generate a key in your account settings",
    hint_url: "https://example.com/settings/tokens",
    hint_link_label: "Open Token Page",
    secret: true
}))
```

---

## 4. Watch → Phone Controls
- **`POST http://127.0.0.1:8765/find-phone`** — Rings the paired phone (even on silent, if enabled in **Watch Tools**).
- **`POST http://127.0.0.1:8765/toggle-dnd`** — Toggles Do Not Disturb on the paired phone (if enabled in **Watch Tools**).
