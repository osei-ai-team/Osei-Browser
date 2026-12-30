# Osei Browser

A premium royal-blue Chromium-based browser project for Windows and Android.

## Current implementation

- Windows desktop shell built with Electron and Chromium.
- Royal-blue Osei Browser toolbar and branding.
- Address/search bar with Google search fallback.
- Back, forward, reload and home controls.
- Isolated preload bridge, context isolation and disabled Node integration in web content.
- Android companion app using the device's Chromium-based Android System WebView.

## Windows development

Requirements: Node.js LTS and npm.

```bash
npm install
npm start
```

Build Windows installers:

```bash
npm run dist:win
```

Installers are written to `dist/`.

## Android

The Android project is in `android/`. It uses Android WebView, which relies on the Chromium-based WebView provider installed on the device. It is not a separately bundled full Chromium build.

## Roadmap

1. Desktop browsing foundation.
2. Tabs, bookmarks, history and downloads.
3. Android browsing app and APK build.
4. Privacy controls, settings and additional features.

This project is under active development. Features not yet implemented are not advertised as available.
