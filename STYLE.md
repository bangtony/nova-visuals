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
| Behind every live preview (`floor`) | `1b1b1b` | `7a859c` |
| Tile around a preview | `1b1b1b` | `e2e6ef` |
| The same under the cursor | `262626` | `d2d8e6` |
| HUD text | `ffffff` | `20212c` |
| HUD secondary text | `b6b8c4` | `5b5e70` |
| HUD warning | `ff777a` | `b41932` |

- A color that the player chooses has the same buttons everywhere: a round sample with the name beside it, a brush on `Custom`, and a real spectrum on `RGB` or `Rainbow` (`Menu.colorButton`). `Rainbow` means all hues, in the button and in the effect.
- Take the accent from `style.visibleAccent()` or `gearColor(hot)`. Never write an accent color into the code: the player chooses it.
- Chosen or switched on: the accent at `1e` alpha as the fill, and a 2.5 outline. In a segmented control: a pill with the accent at `40` alpha.
- The dark backgrounds of previews are neutral. No blue in them.
- Other colors are allowed only where they show a real thing: a sky, a potion, an item.

## Text and icons

- Only Poppins, from the fonts of `Menu`: SemiBold for titles, buttons and values, Medium for the names of sliders, Regular for descriptions.
- Sizes in a settings window: title 33, rows with an icon 29, buttons 26, sliders 25, options 21 to 24.
- Short names in normal English: `Low armor`, `Send test`. No capitals for a whole word, no exclamation marks, no explanations inside the window.
- Icons come only from `MenuIcon`: a 24x24 grid, thin round lines, no fill. If one is missing, draw it there in the same way. Do not reuse an icon that means something else, and do not use emoji or pictures. Every one of them moves, see [Living icons](#living-icons).
- Digits that change have a fixed width (`HudPaint.text`), so that nothing trembles.

## Living icons

Every icon in the menu moves all the time: in the sidebar, on the cards, in the headings, in every window, in the search. A new tab, card or window has to have living icons from the first day, and gets them almost for free.

How it works: `MenuIcon` describes the lines of a symbol in parts. A painter does not draw an icon into the picture, `Menu.render` collects it with its place, size and color (`IconLayer`). `IconStage` keeps the time of every icon, `IconMotion` says how its parts move, and the graphics card draws all icons of a page in one call. Nothing is painted anew for it.

### Adding an icon

1. Draw the symbol in `MenuIcon.symbol`. Call `g.part()` before every line that has to move on its own.
2. Give it a motion in `IconMotion.pose` that shows what the thing does: the gear turns, the bell swings, the rain falls, the slider slides. Without one it only breathes, which is not enough for a new feature.
3. Give it a length in `IconMotion.seconds`: about 2 to 4 seconds, more for a slow thing such as a clock.
4. In the painter, call `zone(x,y,w,h)` (or `rowZone(cy)` for a row of a window) with the clickable area, right before `MenuIcon.X.draw(...)`. Under the cursor the icon moves faster and takes the accent color.
5. A new canvas of `MenuTextures` hands its `icons` to `IconStage.add` with the same place, scale and opacity as the picture, and with a `Clock` of its own.

### How it moves

- It never stops and never jumps. A round begins and ends exactly at the still icon, with the same speed: use `arch`, `sway`, `roll`, `visit`, or a constant turn by an angle after which the symbol looks the same. `glide` only for something that has faded out at its end.
- Calm: turns there and back up to about 15 degrees, moves up to 2 units of the grid, growth up to 15 percent. No blinking, no bouncing, no shaking.
- At every moment it can be recognized. A gap that runs along a line (`stream`, `shimmer`) stays short, and a part never disappears for long.
- Lines keep their width. Move, turn and grow the parts, do not scale the stroke.
- The icons of a page set off one after another, not all at once. The clocks do that.
- What two surfaces share goes on without a break (`Clock.share`). A repaint of a surface does not restart its icons.

### What stays still

- Icons in the HUD, in the name tag and in notifications. Only the watermark lives, see below. They are in front of the eyes during the whole game and must not distract.
- Checks, plus, minus and small arrows inside buttons.

### The title

`TitleMark` draws the logo, the name and the version of the mod. All three have the violet of the logo, or the accent when the player chooses it in Settings → Title color. The color and white run through the name, one round in 4 seconds, as in Nova Utilities. The logo has the smooth outline of the original (`NovaMark`), here and everywhere else, never a pixel version. It moves as one piece: violet flows inside it, two small comets with soft tails fly around it on paths that always change and always cross, a few tiny stars light up and go out, and a small light breathes around it. The version is always the real one (`Boot.version()`), small, with a wide and faint light. This is the only place where text and a logo glow.

The watermark shows the same living logo and name, always in the accent (`TitleMark.drawSmall`). On a small logo the shader itself keeps comets and stars about one pixel large, shows fewer stars and less contrast, so that the outline stays easy to see. Its icons are the living ones of the menu, in the accent.

### Numbers that change

A readout that changes while the player looks at it counts to its new value in 260 ms and swells by up to 7 percent, outward when it grows and inward when it falls: `FrameStats` at the bottom of the menu, `WatermarkHud.Count` in the watermark. Every digit has the same width, so nothing next to it shakes, and a value that keeps changing finishes one count before the next one. The digits come once from a picture; counting only moves them.

### The title of a page

Every page has its icon in front of its name, the same one as in the sidebar (`Menu.header`). A page inside another one shows the way back first, `Visuals / World`. That name is a button: under the cursor it grows by 9 percent, gets the text color, and shrinks back when the cursor leaves (`PageMotion.back`). It is a picture of its own, so growing does not repaint the page.

## Home

- The page tells the state of the game at one glance and leads to everything else. What shows a page is a button to it, and every number is real.
- The large card is space, and space is dark in both themes, with white words on it. The black hole is drawn by our own shader (`home.fsh`): the disc and the ring of light have the accent color and shimmer into the hues beside it, the hole itself is black. Its size, its tilt and its place at the right edge are chosen. Do not change them.
- One small planet stands to the left of the hole and is always visible. No second one.
- Words stand on the calm left side. Nothing bright passes behind them.

## Cards in the menu

- One line in the list of the page in `Menu.java`: icon, name, description. The card, the grid and the panel around it follow from the list.
- A card has its name and one control. A live preview belongs into the window behind it, not onto the card.
- Look at the page after adding a card. The last row must be fully visible, also during the change of a page.
- What the Studio shows has its card only there, never a second one in a tab. The cards of the kill effects come from one list, `KillStudio.CARDS`. A new one makes all of them narrower, so look at the longest name in every language.

## Long lists

- A list shows at most ten rows and scrolls smoothly. The rows never shrink to fit.
- The bar on the right is a rounded capsule that is there only when something is hidden. It ends in line with the field above, takes the accent color and grows to the left under the pointer. The rows leave room for it.
- The rows fade out softly at the edge where the list goes on. Use the bar of `NovaScreen.drawScrollbar`.

## Settings windows

A window is 760 wide with a header of 92. The content is 696 wide, from x=32 to x=728. The order is always the same:

1. **Header**: icon, name, grip dots, `Reset`, close. Every window has all of them.
2. **Preview**: `stage(y,h)` with the live result, or tiles where every choice shows itself (crosshairs, knives, skies). It starts at y=112. Styles that do not fit on one page get tabs above the tiles, like in Auras. A page with one style shows it over the whole width.
3. **Choices**: `option(...)` for things that are switched on and off, icon above the name, up to four in a row. `segments(...)` for one of several. `colorControls(...)` for a color. A `Toggle` for one main switch.
4. **Sliders**: `parameterSlider(...)`, 62 to 64 apart.
5. **Actions** after a `separator(...)`: icon and name on the left, a button with an icon on the right (`action(...)`). HUD widgets end with `Widget size` and `Widget position`.

- When a window has two rows of the same kind, each gets a heading.
- 12 between tiles, about 20 between groups, corners of 19 to 22 for tiles and 30 for the window.
- Everything clickable changes its tile under the cursor. The clickable area is exactly the drawn one: take both from the same constants (`Menu.optionX`, `Menu.optionAt`).
- A window that needs a lot of room for one thing, such as drawing a crosshair, opens a second one on its right (`CrosshairPad`). The first one glides aside when there is no room, and returns afterwards. Escape closes the second one first.
- A window that needs a list, a large preview and many numbers at once is wide, with three columns: `SwingEditor` has its places, `SwingArt` its drawing. Use the same rows, sliders and tiles there.
- Do not build rows of plain text buttons, and do not invent a new kind of slider, switch or button.

### Windows made of parts

A new feature is a `Panel`: a list of ready parts (`Options`, `Choice`, `Slider`, `Tint`, `Key`, `Text`, `Action`) in the order from above. The window, its height, the search, saving and **Reset** follow from the list. Add the panel to its page in `Panels` and its name to `TrackerDialog.Widget`, and draw nothing by hand.

- A part that has no effect now, such as the depth of sleeves that are switched off, is made with `only(...)`. It is drawn dim and does not answer.
- When a whole group of parts belongs to one choice, such as a season, the window folds (`folds()`): only the parts of the chosen one are there, and the window changes its height. Rows of dim buttons take room for nothing.
- A preview in the world is a scene of `MiniWorld`: `HandStage` has the hands of the first person, `ZoneOverlay` faces and volumes. A preview of a helper that sends something is a `HelperStage`.
- A zone in the world changes its color smoothly from its middle to its edge (`ChorusZone`), without a hard step between two colors.
- A preview never shows the real name of the player.
- A list inside of a window is a `RowList(least, limit)`: `Panel.list`, `view()` gives the rows with their tools, `picked(row, tool)` answers. It scrolls on its own and has a drawing for the case that there is nothing in it.
- What is done with the chosen row stands beside the list as `Panel.Commands`, below its preview, not in a column of buttons under the list. A preview is large and shows a scene of blocks in 3D, never a flat pixel picture. A button says what the next click does: `Create code` → `Creating` → `Copy code` → `Copied`. The result is told by the button itself, only problems use the heading. What takes something away asks for a second click.
- A `Choice` whose values are numbers has no icons (`null`), one whose values are things has them all.
- What stands at a place of the world is a `HudTag`, found with `HudSpace`. What belongs to the crosshair is a `HudTag` below it.
- A key is named with `ShortcutDialog.key`, as it is printed on the keyboard. The game would say a letter of the current layout.

## Previews

- A preview uses the code that draws the real thing, with the settings of this moment. Not a picture and not a copy.
- It moves by itself, calmly, and repeats every few seconds.
- It runs only while its window is open, and is released when the window closes.
- It stays inside its stage at every setting. Check the largest values.
- The light behind it rises from the lower edge (`shine`): the colors of the style behind an effect that shines, a faint white (`PLAIN`) behind everything else, such as wings, knives, arrows and widgets. The accent never colors a background. No round spots of light in the middle.
- Every live preview in every window has the same background, `floor`. Light cannot be seen on white, so in the light theme it is a calm slate, and the tile stays around it as a frame (`galleryTile`). Text on it uses `floorText`. The effects keep their own colors in both themes.
- What it shows fills the stage. A figure is large and cut at the belt or shown whole, never tiny and never without feet.

For **Studio**, **Shader Editor**, **Friends**, **Title screen**, **Atmosphere**, **Execution**, **Graphics of scenes**, **Edges**, and **shader-pack integration**, read [SCENES.md](SCENES.md).

## Languages

- Every text goes through `Lang.of` or `Lang.with`, and gets its line in `languages.txt` in all six languages together with the feature.
- The name of a feature stays English in every language: on its card, in its window, in the search and in notifications. Its line begins with `=`. Its description and settings are translated, and a sentence that mentions the feature uses the English name. `Lang.thing` gives the translation where the same word means the thing itself, like the fog in No Render.
- Leave room: Spanish and Polish are up to a third longer than English. A name that is a little too long gets a little smaller first, and only then ends in dots.

## The sidebar

- Friends, Studio and Settings are one block at the bottom and always stay there. Every other page belongs into the list above. When it does not fit, the whole block scrolls together with its heading (`Navigation`), from the search down to Friends, with soft ends and a thin bar. It rests on whole links.
- A page holds five rows of three cards and does not scroll. The sixteenth card needs another page, like the four of Auction.

## HUD widgets and notifications

- The background is the frosted glass of `TrackerGlass`. It follows the common `Widget blur`, the theme and the light from above. No own backgrounds, no own blur, no own opacity slider.
- Corners of 14 to 19, a barely visible outline, a thin slash (`HudPaint.slash`) between the parts of a line, small icons in the accent color.
- No glow around logos, text or cards, no gradients on text, no thick colored borders.
- Attached widgets become one piece of glass with round inner corners (`HudMerge`). The content of a widget must still be easy to read there: on light glass the text is dark and has no dark outline.
- A new widget is a `HudPiece`, so that it has the lines, the snapping and the attaching of the others.
- A widget has a size, can be moved in the layout editor and stays on the screen.
- An item in a widget looks like in the inventory of the game: square pixels with hard edges, never smoothed or blurred. Draw it with `HudItems`; `GearItems` puts it on whole pixels of the screen once it rests.
- A widget that shows the same as a part of the game takes its place: while the potion widget is on, the effect icons in the corner are off.
- The hotbar, the player list and the scoreboard are parts of the game: they stay where Minecraft has them and keep its font. They use `TrackerGlass.sheet` for the glass and `TrackerGlass.tile` for rounded slots and rows.
- Notifications have an icon tile, a title, one short line, and the state on the right (a switch or a number). The same event updates the card that is already shown, it does not add another one.
- Inside the menu of the mod all notifications stand in one stack in its lower right corner, above the card of a lobby. Only a window with a question (an update, an invitation, a friend at the door) stands in the middle, larger, and dims the menu, one at a time. In the game they stay in their corners.
- Glass above a menu is drawn by `GlassAbove`, because the glass of the HUD sees only the world. It has the same tint, blur and outline.

## Motion

- Short and soft: 150 to 350 ms, `ThemeTransition.radiusFraction` or exponential smoothing by time. No bouncing, no blinking.
- Appear with opacity and a small shift. Disappear the same way back.
- Move with the matrix. Do not redraw the picture for it.
- **The theme never changes at once.** It comes in the growing circle of `ThemeTransition` (550 ms) from its button, and everything on the screen takes part: the page, the tabs, docks, cards and wheels over a scene, windows of settings, the search, dots and lines. Nothing flips, vanishes or comes back during it, also when the button is pressed again, a window opens or another page is chosen halfway. How to do it in `NovaScreen`:
  - A painting over a page: one `Canvas` for each theme (`MenuTextures.themed`), asked for with `both(look->...)` and drawn with `drawBoth` and `drawBothIcons`. Add it to `MenuTextures.studioIn`, so that the circle waits for it.
  - Something with living parts that know only one theme (a window with previews): draw it in `overlayStyle()`, and `ThemeShot` lays the last old frame over it outside of the circle.
  - Small things like a dot ask `dotStyle`. The light of a scene follows in about the same time.
  - Look at it in the middle of the change, in both directions and with an open window: `Run-NovaMenuBench.ps1 -Scenes reveal`. A new page or window is added to this scene.
- Something that moves all the time, like an icon, has a round without a seam and uses the time of the frame, not the number of frames.

## Effects in the world

- What a player wears takes the light of the world, and glows only when the player asks for it. A glow never washes out the shape: the lines of a white feather stay visible.
- The crosshair inverts what is behind it, like the one of the game (`GUI_INVERT`). Its pixels lie exactly on the pixels of the screen.
- They use the accent or the chosen color and a soft light. They do not hide the opponent, the crosshair or the blocks one is building on.
- People and their parts stay Minecraft: square arms without fingers, faces in the pixels of the skin. An idea from an anime or a video is taken over in its motion, light and rhythm, not in realistic anatomy.
- Fire, smoke and energy have a volume. A flat picture that turns to the camera looks cheap from the side.
- What belongs to a body starts in the body: pieces, sparks and sounds begin at the place where they are made and go along with it.
- A camera of a film never moves evenly. Every way has a curve that starts and ends softly (`HollowScene.ease`), and it shakes a little only when something hits.
- When there is a video to follow, take a picture of it every 0.1 s and compare each step: where the light is, how large it is, what is behind it, and when it changes.
- A sound ends softly, with a tail like in a room, and is never cut off. A sound without a place in the world plays in both ears alike.
- Text over the world needs a ground of its own. White letters on the sky or on snow cannot be read, see `BossBars`.
- Added light only makes a bright place white. A glowing thing also covers what is behind it a little (premultiplied colors, `shatter_air.fsh`). Look at every effect on snow at noon and in the dark.
- A pack of shaders puts its own picture over the whole world at the end of a frame. Draw through `solid`, `translucent`, `surfaces` and `effects` of `Core`: under a pack they come after that picture. Look at a new effect with a pack as well, and do not read poses while `WorldShader.shadows()` is true.

## Before you finish

- Look at screenshots of every screen you changed, in the dark and in the light theme, next to an existing window such as Trails or Minimap.
- Try the smallest and the largest value of every slider and the longest text.
- Nothing is cut off, overlaps or touches an edge.
- Every new icon moves, also after its page has been open for a minute, and at least a dozen moments of its round look right in both themes.
- The rules about FPS and updates in [AGENTS.md](AGENTS.md) apply to every visual detail as well.
