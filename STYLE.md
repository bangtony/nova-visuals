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
- Do not build rows of plain text buttons, and do not invent a new kind of slider, switch or button.

### Windows made of parts

A new feature is a `Panel`: a list of ready parts (`Options`, `Choice`, `Slider`, `Tint`, `Key`, `Text`, `Action`) in the order from above. The window, its height, the search, saving and **Reset** follow from the list. Add the panel to its page in `Panels` and its name to `TrackerDialog.Widget`, and draw nothing by hand.

- A part that has no effect now, such as the depth of sleeves that are switched off, is made with `only(...)`. It is drawn dim and does not answer.
- When a whole group of parts belongs to one choice, such as a season, the window folds (`folds()`): only the parts of the chosen one are there, and the window changes its height. Rows of dim buttons take room for nothing.
- A preview in the world is a scene of `MiniWorld`: `HandStage` has the hands of the first person, `ZoneOverlay` faces and volumes. A preview of a helper that sends something is a `HelperStage`.
- A zone in the world changes its color smoothly from its middle to its edge (`ChorusZone`), without a hard step between two colors.
- A preview never shows the real name of the player.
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

## Studio

- Everything the character wears lives only here, as a tile (`Studio.NAMES`), and not as a card on another page.
- The scene fills the whole page below the line of the header, up to the outline of the pane. Nothing of the page shows around it.
- The camera turns around the player, and everything in the room turns with it: the stars, the clouds, the light and the mirrors. The wall shows the player once at most.
- The player and the controls are always in the free place beside the window of the settings (`Studio.arrange`). They glide there, and nothing jumps.
- A ribbon has no cut ends and does not fold, whichever way the camera looks.
- A cape is cloth (`Cloth`): thin, with uneven folds, a hem and faint marks of wear. It hangs, swings and catches a light breeze by the motion of the player, and never stands still like a board. A new style is only a pattern on it.
- A picture of the player goes on a cape through `CapeArt`. It keeps its proportions unless the player asks for something else.
- The search shows a feature of the Studio as a card (`Menu.studioResult`), all other results stay plain. The icon stands on a tile and the words are in line with the other results. At the right end is a drawing of the thing itself in its colors (`StudioCard`), and a few stars drift around it. A new cosmetic needs a drawing there. A click lets the card grow into the Studio.

## Shader Editor

- Only finished shader packs live here, the ones that the player has added. The mod brings none of its own and does not take loose shader files. Packs and all their settings stay after a restart.
- The picture at the top never moves. Only what lies below it changes: the packs, or the settings of the chosen one.
- Without a pack the dashed place for a file fills the page. With the first pack it goes to its corner. It glows as soon as a file is over it, and a file that does not fit says in one sentence why. Files can also be dropped when the game runs as administrator (`FileDoor`).
- One thing goes before the next one comes, so two pages or two pictures are never seen through each other. A new picture comes behind a light that runs over the stage once. Pictures that are only taken for the comparison are not shown.
- The chosen pack runs in the picture at once, in the library too. Nobody has to open it to see it. Until it is there, the picture from the last time stays.
- The studio shows the real world of the player. Every value changes in it while the slider moves, without any button. What a pack builds into its programs needs a moment, and then the old picture stays with a small capsule on top until the new one is there.
- Before and after show the same place at the same moment, and every piece of the ground is there on both sides. A picture with holes is never shown: the last whole one stays instead.
- The line between before and after stands in the middle at first and can be pulled anywhere over the picture. The light around the picture has its colors.
- A shader is only in this picture. The game behind the menu keeps its own look until "Use in the game" is on. After that a change comes into the game seven seconds after the last one, and "Apply" counts them. "Auto-apply" on the left turns that off, and then only the button does it.
- Every setting is a row of the same height: its name on the left, its value on the right. Up to four short choices stand in the row, more or longer ones open below it as a list. Loose buttons of different widths are not used for choices.
- The names, pages and hints of a pack are its own words. They are not translated and not rewritten.

## Languages

- Every text goes through `Lang.of` or `Lang.with`, and gets its line in `languages.txt` in all six languages together with the feature.
- The name of a feature stays English in every language: on its card, in its window, in the search and in notifications. Its line begins with `=`. Its description and settings are translated, and a sentence that mentions the feature uses the English name. `Lang.thing` gives the translation where the same word means the thing itself, like the fog in No Render.
- Leave room: Spanish and Polish are up to a third longer than English. A name that is a little too long gets a little smaller first, and only then ends in dots.

## The sidebar

- Friends, Studio and Settings are one block at the bottom and always stay there. Every other page belongs into the list above. When it does not fit, the whole block scrolls together with its heading (`Navigation`), from the search down to Friends, with soft ends and a thin bar. It rests on whole links.
- A page holds five rows of three cards and does not scroll. The sixteenth card needs another page, like the four of Auction.

## Friends

- The winter clearing (`LobbyScene`) fills the whole page below the line of the header, up to the outline of the pane, like the stage of the Studio. No contours show around it.
- The player chooses the background with the round gear button at the right end: the winter clearing, a bay at sunset (`LobbyBay`), a camp on a planet (`LobbyCamp`) or a mirror below a galaxy (`LobbyMirage`). They use the materials of the title scenes, but each is a place of its own and never a copy. The lobby itself is the preview.
- Only the host of a lobby chooses. The guests see the same background, a change comes to them as well, and they have no gear button. A new background needs a number in `LobbyStage`, light values, and ground up to the camera of six players.
- The page opens in the lobby and nothing covers it. Cards come only after their button, one at a time, and slide in from the right side. The players walk aside, so they are never behind a card.
- It is a dusk in both themes, with white words and dark glass on it. The cards that slide in follow the theme.
- It is made of the textures of the game and keeps their pixels. Everything in it moves: snow, lamps, cloth, smoke, the ghast. The parallax comes from the camera, never from shifted pictures.
- The players keep their places whatever the camera does, and their names stay below them. Nothing bright lies behind words.
- The accent has the signs of the banners and the northern lights. The lamps of the tree keep their own colors. The snow below the players stays plain: a soft shadow, no rings.
- Below the name of a friend who plays somewhere is a small pill with the place. A click opens a small window beside the cursor, on the same dark glass, with everything needed to go there. A click beside it or Escape closes it.
- Small round buttons in a row of a list have no outline in the accent. Only the sign may take it.
- Whoever is offline is a projection of light, not a missing figure.
- What looks like a button is one. Decoration never answers to the cursor.

## HUD widgets and notifications

- The background is the frosted glass of `TrackerGlass`. It follows the common `Widget blur`, the theme and the light from above. No own backgrounds, no own blur, no own opacity slider.
- Corners of 14 to 19, a barely visible outline, a thin slash (`HudPaint.slash`) between the parts of a line, small icons in the accent color.
- No glow around logos, text or cards, no gradients on text, no thick colored borders.
- Attached widgets become one piece of glass with round inner corners (`HudMerge`). The content of a widget must still be easy to read there: on light glass the text is dark and has no dark outline.
- A new widget is a `HudPiece`, so that it has the lines, the snapping and the attaching of the others.
- A widget has a size, can be moved in the layout editor and stays on the screen.
- The hotbar, the player list and the scoreboard are parts of the game: they stay where Minecraft has them and keep its font. They use `TrackerGlass.sheet` for the glass and `TrackerGlass.tile` for rounded slots and rows.
- Notifications have an icon tile, a title, one short line, and the state on the right (a switch or a number). The same event updates the card that is already shown, it does not add another one.
- Inside the menu of the mod all notifications stand in one stack in its lower right corner, above the card of a lobby. Only a window with a question (an update, an invitation, a friend at the door) stands in the middle, larger, and dims the menu, one at a time. In the game they stay in their corners.
- Glass above a menu is drawn by `GlassAbove`, because the glass of the HUD sees only the world. It has the same tint, blur and outline.

## Motion

- Short and soft: 150 to 350 ms, `ThemeTransition.radiusFraction` or exponential smoothing by time. No bouncing, no blinking.
- Appear with opacity and a small shift. Disappear the same way back.
- Move with the matrix. Do not redraw the picture for it.
- Something that moves all the time, like an icon, has a round without a seam and uses the time of the frame, not the number of frames.

## Effects in the world

- What a player wears takes the light of the world, and glows only when the player asks for it. A glow never washes out the shape: the lines of a white feather stay visible.
- The crosshair inverts what is behind it, like the one of the game (`GUI_INVERT`). Its pixels lie exactly on the pixels of the screen.
- They use the accent or the chosen color and a soft light. They do not hide the opponent, the crosshair or the blocks one is building on.
- A pack of shaders puts its own picture over the whole world at the end of a frame. Draw through `solid`, `translucent`, `surfaces` and `effects` of `Core`: under a pack they come after that picture. Look at a new effect with a pack as well, and do not read poses while `WorldShader.shadows()` is true.

## Before you finish

- Look at screenshots of every screen you changed, in the dark and in the light theme, next to an existing window such as Trails or Minimap.
- Try the smallest and the largest value of every slider and the longest text.
- Nothing is cut off, overlaps or touches an edge.
- Every new icon moves, also after its page has been open for a minute, and at least a dozen moments of its round look right in both themes.
- The rules about FPS and updates in [AGENTS.md](AGENTS.md) apply to every visual detail as well.

## Graphics of scenes

This is mandatory for every scene of blocks: the beach, the new year, the lobby of Friends and everything that comes later. The light is in `SceneLight`, so a new scene uses that class and does not write its own. A scene without one of these points is not finished.

### Quality

- Scenes have the highest quality. They are painted 2 times larger than the screen and made smaller, so edges are smooth and everything stays sharp. No FXAA, no blur over the whole picture.
- No pixels that are not meant: skies, clouds, galaxies, glow and shadows are smooth. Only blocks have the pixels of blocks.
- Block pictures are read with `calm.glsl`, so that nothing flickers when the camera moves.
- No two surfaces lie in the same place. `Layers.part` moves them apart at the end of `build`.
- Nothing random may look like a grid, a row or a pattern: stars, stones, leaves, snow.

### Light and shadow

- One main light, the sun or the moon, stands where one sees it in the sky or just outside of the picture. Everything throws a real shadow from it, the player with wings and cape as well. Painted round spots are not enough.
- Only things that one sees throw a shadow into the picture. A shadow from something outside looks like a mistake.
- One can tell from a shadow what throws it. It is sharp where it begins and softer further away, leaves and branches leave holes in it. No gray spots without a shape, and no long hard lines across the ground.
- A shadow is never black and never gray. It keeps the color of the ground and takes a little of the sky.
- Corners and gaps are darker (SSAO), and light bounces from bright things to what is next to them.
- Things that stand in the light have a bright side and a dark side. A scene in which everything is equally bright is flat.

### Air, glow and lens

- A very light haze in the color of the sky, with rays of light in it. One feels it more than one sees it.
- Glow around everything bright: lamps, flames, the sun, its way on the water. White things keep their detail: snow, sand, foam and clouds never become one white area.
- The sun and the moon make a flare in the lens as in a real photo: a white middle, an amber glow, soft rays of different length, a few round warm lights on the line through the middle and one small bright spark. It wanders with the cursor and goes away when something stands in front. No rainbow of colors.

### Motion

- Everything lives, but nothing has a rhythm that one notices. Animals, leaves, comets and gusts come at random times, from random sides and in random numbers, sometimes alone.
- Wind is mostly light, with a gust now and then that rolls through the scene. Every leaf moves in its own way and most at its tip, a stem gives way only a little. The shadow moves with it.
- What passes close to the camera is fast, blurred along its way and rare.
- Everything in measure: one or two things to look at, the rest stays calm behind the player, the name and the buttons.

### Before a scene is finished

- Look at it with the cursor in the middle, at the left and at the right, at every hour of the day it has, and in a small and a wide window. Enlarge the ground, the edges and the darkest places.
- Dark or bright rows that stay in the same place on the screen are a mistake of the shader, not of the scene. Small pictures of light read the depth only through `scene_far.fsh` and `middle()`.
- Compare it with a real photo of such a place, and with the scenes that exist: no scene is a copy of another one.
- Watch the use of the graphics card. Less work must come from smarter steps (smaller pictures of the depth, painting once, fewer points where nobody sees them), never from worse looks. Tell the user the numbers.
- Scenes live only in menus. Nothing of them is computed, and no picture is kept, while one plays.
## Edges

- The edge of a round shape is never cut off. A quad that a shader fills with a round shape is always at least one pixel larger than the shape on every side (`ROOM` in `FriendsPage` and `HomePage`), because half of the soft edge lies outside of it.
- Look at every new button at 5 times its size: all four sides and all four corners have the same outline.
- Block pictures in a scene are read with `calm.glsl`. One point for each pixel flickers as soon as the camera moves.

## Title screen

- Every button is a glass card of its own with the letters of the widgets, without slashes between them. A button without words is a square, and its icon always moves. Only the name above the player has the pixel font of the game.
- The player chooses the scene in the settings: the new year, the galaxy, the beach or the planet. The scenes of blocks are painted 2 times larger than the screen and made smaller, never blurred with FXAA. The lobby of Friends does the same.
- New year: a frozen lake at night with a huge tree, garlands from its star, a train, Santa, penguins and northern lights, all made of blocks. It must not look like the lobby of Friends. No banners and no year.
- Its ice is that of a real deep lake: clear and blue, not black. Cracks are pale walls that lean and go down into the dark, with an even upper edge, and they fade away where they end. No glowing lines.
- Fish below the ice are our own, made of small blocks: round bodies, clear fins and tails, a smooth swing. They are rare and never regular, and mostly alone.
- Beach: a summer in the Caribbean by day, at sunset or at night. White sand, turquoise water that becomes blue further out, waves that run to the feet of the player and leave the sand wet, palms whose shadows are a fine lattice with sun between the leaves, towers of clouds. Everything lives: crabs, parrots, gulls, dolphins, boats, a ball in the wind. No house.
- Planet: the player stands on a planet so small that one sees how round it is, with a fox, a rose below glass, a telescope and a tree whose blossoms pulse. Above it a galaxy of tiny shining blocks: most are dim and colored, only a few glow, and no arm becomes a white band. The sun is small, cold and white with the long rays and the chain of round lights of a real lens, never orange. Rare things pass by: a comet, a whale.
- Galaxy: the sky is a deep violet night from the horizon to the top, without a bright line where it meets the mirror, with the Milky Way on the left. No pink or orange sunset. It is smooth, in the full resolution of the screen, and everything in it moves slowly: the stars, the gas, the thin clouds and the light. No mountains, islands or blocks.
- The player stands on a dark mirror. The reflection is always darker than what it shows.
- Trails and jump waves are not shown there.

## Weather in the world

- `Atmosphere` draws its own snow, blizzard, light rain and autumn. The blocks stay as they are, so nothing of it may look like a block that one can take.
- Snow comes slowly, in patches that grow together, and only where the sky is open. On blocks it is made of the pixels of the game, 16 on a block, without lines between two blocks and without a frame along an edge. On leaves it covers pixel after pixel, each at its own time, in caps and patches that hang over the edge.
- Autumn colors every tree in its own tone, from yellow to red, one after another. Leaves of different shapes turn while they fall, lie on the blocks for a while and fade away. The clouds become a light orange.
- No two footprints are alike: turn, length, depth, rim and the way the foot drags are random, and new snow fills them slowly.
- The wind wanders all the time, has gusts and calm moments, and turns to another side now and then. A change is always a glide, never a jump.
- Fog clumps have two layers with different speeds, so they change their shape while they drift. A sharp edge between fog and a block is a mistake.

## Scenes with people

These rules come from the kill effect `Execution`.

- A body falls the moment it is hit, by numbers of a real fall: it turns over its feet, bends in the waist, the knees give way, the arms come later, and it bounces once. A body that stands still and then lies down is a mistake.
- Pieces have the shape of something torn: rounded, chipped, each one different. No plain cubes.
- Blood has many sizes: a few large drops, many tiny ones, threads between them, and long stains in the direction of the flight. An even pattern looks like paint. It dries and fades slowly.
- Drops on the screen stay near its sides, run down and fade. They never cover the middle.
- Slow motion can always be switched off, and then every part of the scene has its normal speed.
- The camera returns at once when somebody hits the player, and nothing of the scene stays in front of the eyes.
- Sounds are recordings under CC0, read by the mod itself. Their sources are in `sounds/execution/SOURCES.txt`. What the game already has a sound for, such as armor, keeps the sound of the game. A sound comes from the place where it happens, and in slow motion it gets slower and deeper with the picture.
- A thing that one sees up close is a real model with its own metal and scratches. Its license has to allow it, and its author stands in a `CREDITS.txt` beside it and in the README.

## Under a shader pack

A pack has its own sun, shadows and fog. An effect that ignores them looks glued on.

- What lies on blocks or changes their color goes into a second copy of the pack's own program, see `Seasons`. It takes the place from before the pack moves the leaves, so it moves with them. Switched off, the pack runs its first program and nothing costs anything.
- Bodies go to the pack as ordinary geometry, once for the picture and once for the shadows, see `ExecutionStage.give`. Only what the pack cannot know, such as blood, is laid over it, and it multiplies the picture, so light and shadow stay.
- Everything that is drawn over the finished picture (snowflakes, leaves, smoke, haze) takes its light from that picture (`WeatherStage.measure`, `ExecutionStage.measure`), and never from the light map of the game. The numbers stay on the graphics card.
- Look at noon, evening and night with a pack, and at the same leaves in several moments.
