# Style of Nova Visuals

Every card, window, widget and notification of the mod must look as if one person had drawn it. Read this before you draw anything, and compare your result with what is already there. A feature that works but looks foreign is not finished.

Sources of truth: `Menu.java` for the menu and the settings windows, `TrackerGlass` and `HudPaint` for the HUD. Use their methods. If a number below differs from the code, the code is right: correct this file.

## The idea

- Quiet surfaces, one accent color, a lot of air. The accent marks what is on, chosen or can be pressed, nothing else.
- Show, do not describe. Whoever opens a settings window sees the effect itself first, moving with the current settings.
- An icon goes with every name that can be chosen or pressed.
- Everything works in the dark and in the light theme, and with every accent color.

## Colors

| What | Dark | Light |
| --- | --- | --- |
| Text | `eeeeee` | `202129` |
| Secondary text, icons that are off | `a5a5a5` | `555764` |
| Muted text | `919191` | `696b77` |
| Settings window | `141416` | `fafafd` |
| Tile, segmented control | `222226` | `eceef6` |
| The same under the cursor | `303036` | `dfe3f0` |
| Divider, 1.6 thick | `2a2a2e` | `dde0eb` |
| Stage behind a preview | `191b22` | `e8ecf3` |
| HUD text | `ffffff` | `20212c` |
| HUD secondary text | `b6b8c4` | `5b5e70` |
| HUD warning | `ff777a` | `b41932` |

- Take the accent from `style.visibleAccent()` or `gearColor(hot)`. Never write an accent color into the code: the player chooses it.
- Chosen or switched on: the accent at `1e` alpha as the fill, and a 2.5 outline. In a segmented control: a pill with the accent at `40` alpha.
- Other colors are allowed only where they show a real thing: a sky, a potion, an item.

## Text and icons

- Only Poppins, from the fonts of `Menu`: SemiBold for titles, buttons and values, Medium for the names of sliders, Regular for descriptions.
- Sizes in a settings window: title 33, rows with an icon 29, buttons 26, sliders 25, options 21 to 24.
- Short names in normal English: `Low armor`, `Send test`. No capitals for a whole word, no exclamation marks, no explanations inside the window.
- Icons come only from `MenuIcon`: a 24x24 grid, thin round lines, no fill. If one is missing, draw it there in the same way. Do not reuse an icon that means something else, and do not use emoji or pictures.
- Digits that change have a fixed width (`HudPaint.text`), so that nothing trembles.

## Cards in the menu

- One line in the list of the page in `Menu.java`: icon, name, description. The card, the grid and the panel around it follow from the list.
- Look at the page after adding a card. The last row must be fully visible, also during the change of a page.

## Settings windows

A window is 760 wide with a header of 92. The content is 696 wide, from x=32 to x=728. The order is always the same:

1. **Header**: icon, name, grip dots, `Reset`, close. Every window has all of them.
2. **Preview**: `stage(y,h)` with the live result, or tiles where every choice shows itself (crosshairs, knives, skies). It starts at y=112.
3. **Choices**: `option(...)` for things that are switched on and off, icon above the name, up to four in a row. `segments(...)` for one of several. `colorControls(...)` for a color. A `Toggle` for one main switch.
4. **Sliders**: `parameterSlider(...)`, 62 to 64 apart.
5. **Actions** after a `separator(...)`: icon and name on the left, a button with an icon on the right (`action(...)`). HUD widgets end with `Widget size` and `Widget position`.

- When a window has two rows of the same kind, each gets a heading.
- 12 between tiles, about 20 between groups, corners of 19 to 22 for tiles and 30 for the window.
- Everything clickable changes its tile under the cursor. The clickable area is exactly the drawn one: take both from the same constants (`Menu.optionX`, `Menu.optionAt`).
- Do not build rows of plain text buttons, and do not invent a new kind of slider, switch or button.

## Previews

- A preview uses the code that draws the real thing, with the settings of this moment. Not a picture and not a copy.
- It moves by itself, calmly, and repeats every few seconds.
- It runs only while its window is open, and is released when the window closes.
- It stays inside its stage at every setting. Check the largest values.
- What it shows fills the stage. A figure is large and cut at the belt or shown whole, never tiny and never without feet.

## HUD widgets and notifications

- The background is the frosted glass of `TrackerGlass`. It follows the common `Widget blur`, the theme and the light from above. No own backgrounds, no own blur, no own opacity slider.
- Corners of 14 to 19, a barely visible outline, a thin slash (`HudPaint.slash`) between the parts of a line, small icons in the accent color.
- No glow around logos, text or cards, no gradients on text, no thick colored borders.
- A widget has a size, can be moved in the layout editor and stays on the screen.
- Notifications have an icon tile, a title, one short line, and the state on the right (a switch or a number). The same event updates the card that is already shown, it does not add another one.

## Motion

- Short and soft: 150 to 350 ms, `ThemeTransition.radiusFraction` or exponential smoothing by time. No bouncing, no blinking.
- Appear with opacity and a small shift. Disappear the same way back.
- Move with the matrix. Do not redraw the picture for it.

## Effects in the world

- They use the accent or the chosen color and a soft light. They do not hide the opponent, the crosshair or the blocks one is building on.

## Before you finish

- Look at screenshots of every screen you changed, in the dark and in the light theme, next to an existing window such as Trails or Minimap.
- Try the smallest and the largest value of every slider and the longest text.
- Nothing is cut off, overlaps or touches an edge.
- The rules about FPS and updates in [AGENTS.md](AGENTS.md) apply to every visual detail as well.
