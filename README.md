# Aura Launcher

A high-end, deeply customisable home screen for Android TV, Google TV, Fire TV and Android TV boxes.

## Install
On the TV, open **Downloader** and enter:

```
https://github.com/DaveG27/aura-launcher/releases/latest/download/Aura-Launcher.apk
```

That link always points to the newest build. Aura can also update itself: **Customise → System → Check for updates**.

## Make it your home screen
- **Google TV / Android TV boxes:** Customise → Behaviour → *Make Aura the home app*.
- **Fire TV** (Amazon locks the Home button, and newer Fire OS blocks apps from setting themselves up):
  1. On the TV: Settings → My Fire TV → About → press OK on the device name 7 times, then Developer options → **ADB debugging** → On.
  2. On an Android phone on the same Wi‑Fi, install **Aura Setup**:
     `https://github.com/DaveG27/aura-launcher/releases/latest/download/Aura-Setup.apk`
     (Aura shows a QR code for this in Customise → Behaviour → *Set up Home button*.)
  3. Tap **Find my Fire TV**, then choose **OK** on the "Allow USB debugging?" box on the TV.
  It's one-time: Aura keeps the Home button working after that, even through Fire OS updates. Aura Setup can also install Aura on the TV if it isn't there yet.

## What you can customise
- **Rows:** as many as you like, in any order. Custom rows hold your own picks; smart rows show Recently used, Most used, All apps, TV apps or Phone apps. Each row has its own card style, size, layout (scrolling row or wrapping grid) and name display.
- **Cards:** six styles (Banner, Tile, Poster, Icon, Circle, Compact) in four sizes, plus corner roundness, spacing, focus effect (glow + border, border, glow, lift, zoom), zoom amount, border width, dimming of unfocused cards, and shadows.
- **Wallpaper:** a slowly moving gradient (9 palettes, adjustable speed), a solid colour, or your own picture from the device or a web link, with blur, darkening and vignette.
- **Clock & header:** size, font, position, 12/24-hour, seconds, date style, a greeting with your name, and quick buttons for Wi‑Fi and Settings.
- **Look:** accent colour (palette or any hex code), font, text size, screen-edge margin for overscan, and animation speed.
- **Apps:** rename any app, hide apps from the smart rows, choose how All apps is sorted, show or hide phone apps.
- **Behaviour:** open an app automatically on start-up, plus auto-updates.
- **System:** back up and restore your whole setup, or reset it.

## On the home screen
- **OK** opens an app. **Hold OK** or press **Menu (☰)** for options: Move, Add to a row, Rename, Hide, Row options, App info, Uninstall.
- **Move mode:** ◀ ▶ reorder · ▲ ▼ move to another row · OK to finish.
- Press **Menu** anywhere else to open Customise.

## Build
GitHub Actions builds a signed APK on every push to `main` and publishes it as the latest release.
