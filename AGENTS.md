# Instructions for AI coding assistants

You are probably here because someone said "adapt this to my TV". Read this file fully before changing anything. Then read [`DESIGN.md`](DESIGN.md).

## The one rule

**Adapt the content, never the design.** The person wants this home screen on their TV, with their apps and their language. They do not want a different-looking app. Every colour, size, radius, spacing, focus ring and selected state in `DESIGN.md` stays exactly as it is, unless the person explicitly asks to change that specific thing.

## What you may change

- Which apps come first: `VARSAYILAN_SIRA` and `ADLAR` in `HomeActivity.kt`.
- System apps to hide from the grid: `GIZLI` in `HomeActivity.kt`. Find package names with `adb shell pm list packages`.
- A third interface language: follow the `Dil.t("Türkçe", "English")` pattern in `Tema.kt` (add a parameter or a lookup; every visible string needs every language).
- The default accent colour (`Ayarlar.vurgu`), but only to one of the six in `VURGULAR`.
- The painting list: `araclar/tablolar.py` (other painters, other movements), then regenerate `app/src/main/assets/tablolar.tsv`.
- Brand-specific features, following the Ambilight example: detect the brand (`philipsMi()`), and hide the whole feature on other brands.
- The redirect target, if the TV's own home screen is not Google TV's (`com.google.android.apps.tv.launcherx`): update both `res/xml/yonlendirme.xml` and `YonlendirmeServisi.kt`. Find the right package with `adb shell dumpsys activity activities | grep -i home` while the TV's home screen is open.

## What you must not change

- Anything in `DESIGN.md`: colours, the 1920 × 1080 canvas and `Olcu.px()`, type sizes (nothing below 28), radii, spacing, the 6-column grid, focus and selected styles.
- Dark theme only. Do not add a light theme.
- Do not add libraries. The app has one dependency (ZXing for QR codes) and no AndroidX on purpose: it starts in under a second on a slow TV.
- Do not disable or uninstall Google TV's home screen (`launcherx`) or setup apps. The TV boots to a black screen. The redirect service is the safe way.
- Do not widen the accessibility service: it must listen to one package only, with `canRetrieveWindowContent="false"`.
- Do not put any personal data in the code: no IP addresses, no home location, no names, no passwords or keys. Location, channels and credentials are entered on the TV and stay in the app's private storage.

## Mistakes already fixed (don't bring them back)

These happened while building this app. Each one looked fine in code and was wrong on the TV.

1. **Text cut off in a fixed box.** The clock showed "16:" because the text view was given a fixed width. Let text measure itself (`-2` / wrap content), and when a line can be too long, drop the least important part (the greeting) instead of cutting.
2. **Focus rings clipped inside scrolling panels.** A `ScrollView` cuts what is drawn outside its children. Fix: the scroll view sits inside a clipping `FrameLayout`, has 8 px padding and `clipToPadding = false`. Every parent of a focusable item needs `clipChildren = false`.
3. **Content sliding over the panel title** when scrolling. Same fix as 2: the clipping container, not the scroll view, decides where content stops.
4. **"Selected" written on a selected card.** Cards show selection with the darker border and tinted fill from `DESIGN.md`, not with text or a tick.
5. **Two outlines on focus** (a ring plus a second line). One 4 px ring only.
6. **Focus jumping to the first item** after a panel rebuilds. Use `odakSirasi()` and pass it to `panelAc(tur, odak)`.
7. **Text smaller than 28 px.** It can't be read from the sofa.
8. **Pastel accent colours.** They disappear on the dark background. All accents share one saturation and lightness.
9. **Short long-press starting "move" mode** by accident. Moving starts only after holding OK for 1.5 s; Back cancels without saving.
10. **Turning off Google TV's own home screen.** The TV stayed on a black screen after a restart.

## How to check your work

Install on the TV (see `README.md`), then take screenshots and look at them yourself:

```
adb exec-out screencap -p > screen.png
```

(On Windows run this in Command Prompt, not PowerShell; PowerShell corrupts the image.)

Open panels directly for testing:

```
adb shell am start -a com.evim.anaekran.AYAR -n com.evim.anaekran/.HomeActivity --es panel ayarlar
```

Panel names: `ambi`, `gorunum` (appearance), `ayarlar` (settings), `ekle` (apps and channels), `kanal` (add channel), `konum` (weather location), `hdmi`. Screensaver: `--es panel saat`; its mode: `--es koruyucu saat|tablo|kapali`.

Before you say it's done, check every screenshot against this list:

- [ ] Every focused item has exactly one 4 px accent ring, nothing clipped.
- [ ] No text is cut off or ellipsized where it shouldn't be; nothing is smaller than 28.
- [ ] Selected states look like `DESIGN.md` §6.
- [ ] Moving focus with the remote reaches every button, and Up from the first app reaches the top row.
- [ ] Panels scroll without content covering the title.
- [ ] Both languages fit.

## Code map

The code uses Turkish names. The words you'll meet most:

| Name | Meaning |
|---|---|
| `kur()` | build the home screen |
| `panelAc(tur)` / `panelKapat()` | open / close a side panel |
| `HalkaKap` | focusable container that draws the focus ring |
| `Olcu.px()` | design pixels → screen pixels |
| `Renkler`, `KOYU`, `VURGULAR` | colour set, the dark theme, accent colours |
| `Ayarlar` | saved settings |
| `Dil.t(tr, en)` | text in Turkish and English |
| `uygulama` / `Uyg` | app |
| `kanal` | YouTube channel |
| `sira` | order of apps on the home screen |
| `tasima` | move mode (rearranging) |
| `hava` / `DisHava` | weather / outdoor air quality |
| `Konum` | weather location |
| `koruyucu`, `SaatDream` | screensaver |
| `tablo` | painting |
| `satir`, `grup`, `hap`, `kap` | list row, row group, pill button, card container |
| `secili`, `odak` | selected, focus |

Files:

- `HomeActivity.kt`: home screen, top row, grid, panels, move mode.
- `Tema.kt`: design values, settings, language, `HalkaKap`.
- `Hava.kt`: weather, location search, air quality.
- `SaatDream.kt`, `Tablo.kt`: screensaver (clock, paintings).
- `Kanal.kt`, `KanalSunucu.kt`: YouTube channels and the phone page (QR).
- `Ambi.kt`: Philips Ambilight (local service on the TV itself).
- `YonlendirmeServisi.kt`: sends the Home button to this app.
