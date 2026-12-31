# Stuff SIDELOADED Mini-App Guide (for Agents and Developers)

This document is the exact specification for building and packaging a sideloaded web mini-app (`.stuffapp`) for Stuff.

## 1. Bundle Layout (`.stuffapp` ZIP)

A `.stuffapp` bundle is a standard ZIP archive containing `manifest.json` at the archive root plus your web entry file (default `index.html`) and any local assets (`.js`, `.css`, `.json`, `.svg`, `.png`, `.jpg`).

```text
my-miniapp.stuffapp
├── manifest.json
├── index.html
├── app.js
└── styles.css
```

## 2. `manifest.json` Schema

```json
{
  "id": "com.example.counter",
  "name": "Quick Counter",
  "version": "1.0.0",
  "kind": "web",
  "entry": "index.html",
  "capabilities": ["storage", "theme", "haptics"]
}
```

Field rules:
- `id` (required): must match `^[a-z0-9][a-z0-9._-]{1,40}$` (lowercase letters, digits, `.`, `_`, `-`, length 2 to 41).
- `name` (required): non-empty display name shown in the launcher drawer and header.
- `version` (optional): defaults to `"1.0.0"`.
- `kind` (optional): `"web"` (default) or `"apk"`.
- `entry` (optional for `"web"`): defaults to `"index.html"`. Must be a relative path with no leading `/`, no `\`, and no `.` or `..` segments.
- `capabilities` (optional): array of strings filtered against the 6 allowed capabilities below. Unknown capabilities are dropped.
- `packageName` / `certSha256` (required for `kind: "apk"`): Android package name and lowercase SHA-256 hex of the APK signing certificate.
- `signature` / `publicKey` (optional for local `.stuffapp`): Base64 Ed25519 signature over the entry file bytes and X.509 SPKI public key.

## 3. Sandbox Limits & Profile Isolation

- **ZIP size limit**: 24 MB maximum (`24 * 1024 * 1024` bytes).
- **Extracted size limit**: 48 MB maximum total extracted bytes.
- **Path traversal**: Every ZIP entry is resolved against the app's directory using `canonicalPath`; any path escaping the root fails installation.
- **Profile isolation**: Installed per-profile under `profiles/<profileId>/sideloaded/<id>/`. Guest profiles cannot install or run sideloaded apps.
- **Process pool**: Web sideloads run in 4 pooled isolated processes (`:iso_sideload_0` through `:iso_sideload_3`) under the `SideloadHostActivity0..3` host classes. There is no cap on installed apps: a slot is picked each time an app is opened, preferring a process that is not already hosting another sideloaded app. The app's identity is the `sideload_app_id` extra in its launch intent, never the host class.

## 4. Origin, CSP, and WebView Restrictions

- Files are served exclusively from `https://stuff.local/` via `WebViewClient.shouldInterceptRequest`.
- Any request outside `https://stuff.local/` (including external HTTP/HTTPS fetches, CDNs, or third-party scripts) is blocked with HTTP `403`.
- **Content-Security-Policy** header applied to every response:
  ```text
  default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:;
  ```
- WebView settings disable `domStorageEnabled` (`localStorage`/`sessionStorage`), `allowFileAccess`, `allowContentAccess`, and mixed content. Use `window.Stuff.storageGet` / `storageSet` instead of `localStorage`.
- Every served HTML document gets one inline `<script>` injected at the top of `<head>`, before any of your own scripts. It defines the `window.Stuff` object (the native bridge itself is hidden as `window.StuffNative`) and replaces the `window.sessionStorage` getter with one that throws `TypeError`, the same error `localStorage` throws.

## 5. `window.Stuff` JS Bridge & Allowed Capabilities

Only these 6 capabilities exist in `StuffSideloadManifest.ALLOWED_CAPABILITIES`:
`storage`, `theme`, `haptics`, `clipboard`, `capsule`, `immersion`.

Every method checks its capability before acting:

| Capability | JS Method | Return / Behaviour |
|---|---|---|
| `theme` | `window.Stuff.getTheme()` | Returns `"dark"`, `"light"`, or `"denied"`. |
| `haptics` | `window.Stuff.haptic()` | Triggers a keyboard-tap haptic on the WebView. |
| `storage` | `window.Stuff.storageGet(key)` | Returns stored string or `null` (backed by per-app `SharedPreferences`). |
| `storage` | `window.Stuff.storageSet(key, value)` | Persists string value; returns `true` or `false`. |
| `clipboard` | `window.Stuff.copyText(text)` | Copies text to system clipboard; returns `true` or `false`. |
| `immersion` | `window.Stuff.immerse(text)` | Translates text via active Stuff word immersion, or returns input unchanged. |
| `capsule` | `window.Stuff.postCapsule(title, subtitle)` | Posts/updates a Live Capsule (`title` max 60 chars, `subtitle` max 90 chars). |

## 6. Signing Truth (Local vs Verified Store)

- **Local `.stuffapp` install**: If `signature` and `publicKey` are present in `manifest.json`, Stuff verifies the Ed25519 signature over the **entry file bytes only** and records `signatureVerified` in `.stuff_record.json`. Launch is **not** blocked when unsigned or unverified for local user-picked `.stuffapp` files.
- **Wrapped APKs (`kind: "apk"`)**: Certificate SHA-256 pinning (`certSha256`) **is** enforced against the installed Android package's signing certificate.
- **APK copies**: Wrapping an installed app or importing a loose `.apk` copies the APK into `profiles/<profileId>/sideloaded/<id>/base.apk`. Stuff's copy is what it manages; the system install is only needed to run the app. If the system install is gone when the app is opened, Stuff installs its own copy again (through a `PackageInstaller` session, so the user must allow Stuff to install unknown apps). Uninstalling the app from Stuff also asks the system to remove the installed package.
- **Files handed over by other apps**: Stuff accepts `.stuffapp` files from file managers (`ACTION_VIEW`, MIME `application/octet-stream`, `application/zip` or `application/x-stuffapp`, plus a `.*\.stuffapp` path pattern) and from the share sheet (`ACTION_SEND`). The file is copied into memory, validated, and only installs after Stuff's confirmation screen.
- **Verified App Store**: Verified store catalogs use fail-closed Ed25519 verification of the catalog against pinned Stuff root keys, developer allowlist checks, full-ZIP SHA-256 verification, and developer Ed25519 verification over the entire `.stuffapp` ZIP bytes before installation.

## 7. Unsupported Features

- External network requests (`fetch`, `XMLHttpRequest`, `<script src="https://...">`, external images/fonts).
- `localStorage`, `sessionStorage`, `IndexedDB`, and `file://` or `content://` URLs.
- Native Android permissions (camera, microphone, location, contacts, notifications) from web bundles.
- Custom native Kotlin services or background workers inside `.stuffapp`.

## 8. Install, Update, and Uninstall

- **Install**: Open the Commands app -> Sideload tab and pick a `.stuffapp` ZIP, an `.apk` file, or wrap an installed Android app from the same tab. A `.stuffapp` can also be opened from a file manager's "Open with Stuff" or shared to Stuff. Installed apps appear in the app drawer and in Settings -> Storage under Mini apps.
- **Update**: Re-installing a `.stuffapp` with the same `id` replaces the extracted directory. Process slots are assigned at launch, so there is nothing to preserve.
- **Uninstall**: Uninstall removes `profiles/<profileId>/sideloaded/<id>/` (including the APK copy for `kind: "apk"`, asking the system to remove that installed package too) and refreshes `MiniAppRegistry`.

## 9. Copy-Paste Starter

`manifest.json`:
```json
{
  "id": "dev.example.starter",
  "name": "Starter App",
  "version": "1.0.0",
  "kind": "web",
  "entry": "index.html",
  "capabilities": ["storage", "theme", "haptics", "clipboard"]
}
```

`index.html`:
```html
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Starter App</title>
  <style>
    body { font-family: sans-serif; margin: 20px; background: #111; color: #f5f5f5; }
    body.light { background: #fafafa; color: #17181a; }
    button { padding: 10px 16px; border-radius: 999px; border: 0; font-size: 16px; }
  </style>
</head>
<body>
  <h2 id="title">Starter App</h2>
  <p>Count: <strong id="count">0</strong></p>
  <button id="inc">Tap +1</button>
  <button id="copy">Copy</button>
  <script>
    const theme = window.Stuff ? window.Stuff.getTheme() : "light";
    if (theme === "light") document.body.classList.add("light");
    let count = Number((window.Stuff && window.Stuff.storageGet("count")) || "0");
    const countEl = document.getElementById("count");
    countEl.textContent = String(count);
    document.getElementById("inc").onclick = () => {
      count += 1;
      countEl.textContent = String(count);
      if (window.Stuff) {
        window.Stuff.storageSet("count", String(count));
        window.Stuff.haptic();
      }
    };
    document.getElementById("copy").onclick = () => {
      if (window.Stuff) window.Stuff.copyText("Count: " + count);
    };
  </script>
</body>
</html>
```

## 10. Testing Checklist

1. Zip `manifest.json` and `index.html` at the archive root (`zip -r starter.stuffapp manifest.json index.html`) and verify size <= 24 MB.
2. Confirm `id` matches `^[a-z0-9][a-z0-9._-]{1,40}$` and `capabilities` only lists supported names.
3. Confirm no external URLs, CDNs, or `localStorage` calls remain.
4. Install in a non-Guest profile, launch from the drawer, test light and dark themes, test state persistence across relaunch, and verify Guest profile blocks sideloading.
