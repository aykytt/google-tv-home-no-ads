# Design system

The rules behind every screen of this app. They were set on a real TV, viewed from a sofa about 3 metres away, and corrected after real mistakes (see "Mistakes already fixed" in [`AGENTS.md`](AGENTS.md)). Keep them when you change anything.

All values live in code, mostly in [`Tema.kt`](app/src/main/java/com/evim/anaekran/Tema.kt). This file explains them.

## 1. Canvas and units

- Everything is designed on a **1920 × 1080** canvas, even on 4K TVs (Android TV draws the interface at 1080p).
- Every size goes through `Olcu.px(n)` (or `pxf`), which scales from the 1920-wide design to the real screen. **Never write a raw pixel value.**
- Spacing uses multiples of **4**, mostly 8, 12, 16, 24, 32, 40, 48.
- Screen padding: **96** left and right, **56** top and bottom.

## 2. Colour

Dark theme only. A light theme was tried and was too bright in a dark living room.

| Role | Value | Used for |
|---|---|---|
| Background | `#121214` | Whole screen |
| Card | `#232326` | App and channel cards, accent cards |
| Panel | `#1C1C1F` | Side panel |
| Chip / group | `#F2F2F5` at 10% | Status chips, grouped rows |
| Text | `#F2F2F5` | Main text |
| Secondary text | `#C7C7CC` | Labels, descriptions |
| Muted | `#8E8E93` | Hints, unavailable states |
| Text on accent | `#1D1D1F` | Anything written on an accent colour |
| Scrim | black at 36% | Behind an open panel |

**Accent colours** (`VURGULAR`): Pink `#F74F9E` (default), Yellow `#F7CD50`, Sky blue `#50BFF7`, Mint `#50F7B1`, Coral `#F78250`, Lavender `#B377F9`.
- All share the same saturation and lightness (HSL 91% / 64%; lavender 72% for contrast), so they feel like one family. Pastel versions were tried and removed: they disappeared on the dark background.
- Each one is at least **3:1** against the background (focus ring) and at least **5:1** with dark text on top.
- One accent at a time. It marks focus, "on" states and the selected item. Nothing else is coloured.

## 3. Type

System font only. Sizes in design pixels:

| Use | Size | Weight |
|---|---|---|
| Clock (home) | 72 | 600 |
| Panel title | 44 | 700 |
| Section title | 32 | 600 |
| Body, labels, buttons, rows | 28 | 400–600 |
| Remote key label (the only exception) | 24 | 600 |

**Nothing below 28** except remote key labels. This is the smallest size that reads comfortably from the sofa.
Numbers that change (clock, values) use tabular figures (`fontFeatureSettings = "tnum"`) so they don't jump.

## 4. Shapes and sizes

| Element | Height | Corner radius |
|---|---|---|
| Top-row pill button | 64 | 32 |
| Round icon button | 64 × 64 | 32 |
| App / channel card | 140 | 24 |
| Panel row | 72 | 20 |
| Row group background | (content) + 8 padding | 28 |
| Side panel | full height, 680 wide, 24 from the edges, 48 padding | 40 |
| Status chip | 44 | 20 |

Grid: **6 columns**, 24 gap. The last row is filled with empty space so cards stay the same width.

## 5. Focus (the most important rule on a TV)

The remote has no pointer, so focus is the whole interface.

- Focus = **one 4 px ring in the accent colour**, drawn outside the element (`HalkaKap`). No second outline, no glow, no colour change of the whole card.
- App and channel cards also **grow 6%** and lift when focused; their label turns bright and semi-bold.
- Every focusable thing is a `HalkaKap`. Don't make focus look different in one place.
- After a panel rebuilds (for example after you pick a colour), **focus stays on the same item** (`odakSirasi()`).
- From the first app, pressing Up goes to the first button of the top row (`ustIlkId`).

## 6. Selected and "on" states

- **Selected card** (for example the current accent colour): a **4 px border in the card's own colour darkened 45%**, and a **fill of the card colour mixed with 16% of that colour** (`karistir`). No "Selected" text, no tick mark.
- **Selected row in a list** (for example the current Ambilight mode): the row is filled with the accent colour, its text turns dark (`#1D1D1F`), and "Selected" appears on the right.
- **Main action row** (for example "Add a YouTube channel"): same accent fill, with a short hint on the right ("From phone").
- **Segmented control** (Clock / Paintings / Black screen, language): the chosen segment gets the card colour; the others are transparent.
- **Switch**: accent-coloured track with the knob on the right when on; faint track, knob on the left when off.

## 7. Panels

- Panels slide in from the right over a dim scrim; the home screen behind can't be focused.
- Title on the left, "Close" button on the right. Back also closes.
- Long panels scroll inside a clipping container with 8 px inner padding (`clipToPadding = false`): focus rings are never cut, and content never slides over the title. A soft fade at the edges shows there is more.

## 8. Writing

- Short, plain words. Say what happens: "Dims the lights that are on to 10%", not "Enable dimming mode".
- Every text exists in both languages: `Dil.t("Türkçe", "English")`.
- If space runs out, drop the least important part (the greeting goes before the date). Never cut a word in the middle.
