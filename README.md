# Home Screen for Google TV

A fast, calm home screen for Google TV and Android TV. No root, no warranty risk, no ads, no "recommended for you" rows. Your apps, your YouTube channels, the time and the weather, and that's it.

Built by [Aykut Yıldırım](https://www.aykutyildirim.com/tv-home-screen) for his own Philips Google TV. The story behind it is on the [blog](https://www.aykutyildirim.com/blog/tv-home-screen).

![Home screen](docs/screenshots/home.jpg)

*The author's own TV. The "Lights" and "Air" buttons come from private add-ons that are not in this repository; the city name is blurred.*

| Appearance | Add a channel from your phone | Ambilight (Philips only) |
|---|---|---|
| ![Appearance panel](docs/screenshots/panel-appearance.jpg) | ![Add a YouTube channel](docs/screenshots/panel-channel.jpg) | ![Ambilight panel](docs/screenshots/panel-ambilight.jpg) |

![Paintings screensaver](docs/screenshots/screensaver.jpg)

## What it does

- **Apps** in a 6-column grid, with each app's own TV banner. Hold OK for 1.5 seconds to move one; Back cancels.
- **YouTube channels** as shortcuts on the home screen. You add them from your phone: scan a QR code and paste the channel link.
- **Weather and outdoor air quality** for your city (from [Open-Meteo](https://open-meteo.com), free, no account). You type the city on your phone; only the city centre is used.
- **Screensaver**: a large clock, or famous Impressionist paintings from Wikimedia Commons, or a black screen. A "simple" option shows only the time, date and weather.
- **HDMI** button that lists your TV's HDMI inputs.
- **Accent colours**: six colours, all tested for contrast on the dark background.
- **English and Turkish** interface.
- **Philips TVs only:** an Ambilight panel (modes and brightness). It stays hidden on other brands.

Small and quick: the APK is about 250 KB and opens in under a second on a 2023 mid-range TV.

## Will it work on my TV?

| TV system | Works? |
|---|---|
| Google TV (Sony, Philips, TCL, Hisense, Xiaomi, Chromecast with Google TV, ...) | Yes |
| Android TV (older Sony, Philips, Nvidia Shield, ...) | Should, but not tested. The redirect is written for Google TV's home screen; on older Android TV you may need to choose this app as the home app yourself. |
| Samsung (Tizen), LG (webOS), Roku, Fire TV, Apple TV | No. These are not Android-based in the same way, so this approach can't run there. |

Tested on a Philips 50PUS8508 (Google TV, Android 14). Other Google TV brands should work, but haven't been tested yet. Reports are welcome in Issues.

## How it stays safe for your TV

- **Nothing in the system is changed or removed.** Google TV's own home screen stays installed. If you uninstall this app, the TV is exactly as before.
- Google TV doesn't let you pick another home screen, so the app uses a small **accessibility service** that does one thing: when Google TV's home screen comes to the front, it opens this one instead. It only listens for that one app (`com.google.android.apps.tv.launcherx`) and never reads what's on your screen. The code is [`YonlendirmeServisi.kt`](app/src/main/java/com/evim/anaekran/YonlendirmeServisi.kt), 23 lines.
- "Google TV" in Settings opens the original home screen whenever you want it.

## Install (Windows, macOS or Linux)

You need a computer on the same Wi-Fi as the TV, about 10 minutes, and Google's free **adb** tool.

### 1. Get adb

Download **SDK Platform-Tools** for your system from Google: <https://developer.android.com/tools/releases/platform-tools>. Unzip it. The commands below are run from inside that folder.

- **Windows:** open the folder, type `cmd` in the address bar, press Enter. Use `adb` as written below.
- **macOS / Linux:** open Terminal in the folder and write `./adb` instead of `adb`.

### 2. Turn on developer mode on the TV

1. Settings → System → About → click **Android TV OS build** 7 times.
2. Settings → System → Developer options → turn on **USB debugging** (on some TVs also **Network debugging**).
3. Note the TV's IP address: Settings → Network & Internet → your Wi-Fi.

### 3. Connect and install

Download `home-screen.apk` from [Releases](../../releases), put it in the platform-tools folder, then:

```
adb connect TV_IP_ADDRESS:5555
adb install home-screen.apk
adb shell settings put secure enabled_accessibility_services com.evim.anaekran/com.evim.anaekran.YonlendirmeServisi
```

The TV asks to allow the computer the first time. Choose **Always allow**.

The third line turns on the redirect. You can also do it on the TV: Settings → System → Accessibility → **Home Screen redirect** → On.

### 4. Set it up

Press Home on the remote. Then:
- Settings (key icon) → **Weather location**: scan the QR code with your phone and type your city.
- Settings → **Add or remove apps and channels**: choose apps, and add YouTube channels from your phone.

### Uninstall

```
adb uninstall com.evim.anaekran
```

## Philips Ambilight (optional)

On Philips TVs the Ambilight panel needs a one-time pairing with the TV's own local service. The TV shows a 4-digit PIN; the pairing gives you a username and password. The open-source tool [pylips](https://github.com/eslavnov/pylips) can do the pairing (Python, any system). Then send the result to the app once:

```
adb shell am start -a com.evim.anaekran.AYAR -n com.evim.anaekran/.HomeActivity --es ambiK YOUR_USERNAME --es ambiS YOUR_PASSWORD
```

The username and password stay on the TV (in the app's private storage). The app only talks to the TV's own service at `127.0.0.1`, never over the network.

## Build it yourself

Requirements: JDK 17 and the Android SDK (Android Studio installs both).

```
# Windows
gradlew.bat assembleRelease
# macOS / Linux
./gradlew assembleRelease
```

The APK is at `app/build/outputs/apk/release/app-release.apk`.

## Make it yours with an AI coding assistant

Want it for your TV, your apps, your language? Give this repository to an AI coding assistant (Claude Code, Codex, Cursor, ...) and say "adapt this to my TV". It will read [`AGENTS.md`](AGENTS.md) first, which tells it what it may change and which design rules it must keep. The design rules are in [`DESIGN.md`](DESIGN.md).

## Privacy

- No accounts, no analytics, no ads, no tracking.
- Internet requests: Open-Meteo (weather, only the rounded city centre), Wikimedia Commons (paintings), YouTube (channel name and picture when you add a channel).
- The phone page for adding channels runs on your home network only while that panel is open, with a new one-time key every time.

## Credits

- Weather and air quality: [Open-Meteo](https://open-meteo.com) (free for non-commercial use).
- Paintings: [Wikimedia Commons](https://commons.wikimedia.org), public domain; list built from [Wikidata](https://www.wikidata.org) with [`araclar/tablolar.py`](araclar/tablolar.py).
- QR codes: [ZXing](https://github.com/zxing/zxing).

"Google TV", "Android TV", "Philips" and "Ambilight" are trademarks of their owners. This project is not affiliated with them.

## License

[MIT](LICENSE). Use it at your own risk; see the license for details.
