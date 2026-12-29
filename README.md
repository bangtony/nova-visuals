# Nova Visuals · Minecraft 26.3

A menu for Windows and Fabric Loader 0.20.1, Java 25. The mod runs on the client. Fabric API does not have to be installed separately for it.

## Home

The first page shows a black hole in the accent color with a small planet beside it, your name, how many features are on, how long you have played and the version. Below are the time and the weather of your world, the FPS with a graph, eight quick switches and the number of active features on every page. Your character stands on the right with everything it wears. The sky, the character and the rows of the list lead to the page they show.

## Friends

Open **Friends** and choose Google or Microsoft. Complete sign-in in the browser. For Microsoft, enter the code shown in the game only at the Microsoft sign-in page. Choose a unique Nova nickname of 3–20 Latin letters, numbers or underscores. A Google account and a Microsoft account are separate profiles, even when the email addresses match. You stay signed in after a restart and after an update, for 180 days since the last visit. The sign-in is encrypted for your Windows account in `config/nova-friends.dat`, and **Sign out** erases it.

The page opens in your lobby, a winter clearing made of the blocks of the game. You stand there yourself, and **Play together** below you has the friends who are online: one click opens the lobby with that friend. Everything else waits behind the buttons at the top and slides in beside you. **Friends** is the list with a search and the tabs **Friends**, **Requests** and **Blocked**, and there you add somebody by the exact nickname. **Chats** has the closest conversations, **Notifications** chooses which cards you see while you play, **Profile** has the presence (invisible appears offline), and **Circle** shows all friends around you. The same button or a click beside the card closes it.

The lobby with a friend shows both of you, the world or the server where the friend plays with its icon, and **Connect**. A server opens at once. For an own world the friend gets a card at the upper right and answers with **Y** (Approve) or **N** (Decline) within a minute. After an approval the world opens for this one visit, and it closes again when nobody is there. Every visit needs a new approval. The way between the two games goes through the service, so no port has to be opened. **Share game** decides whether friends see where you play. It is on by default.

The service at `nova-hub.fun` stores the provider identifier, nickname, status, social connections and chat history. While you play and **Share game** is on, it also keeps the name, the icon and the address of the server or the name of the world, your Minecraft name and skin in memory. Messages travel over HTTPS and are readable by the service. Removing a friend or signing out keeps the history.
## Visuals → World

**Nebula sky** and **Particles** have separate switches and settings gears. For each effect, the **Color** button opens a palette with HEX and RGB fields. **Speed** changes the speed from 0 to 300%. At zero the animation freezes. Settings are kept between launches.

- **Nebula sky** replaces the sky and clouds of the Overworld. Choose the **Mist** haze, the **Aurora** northern lights or the **Vortex** spiral. **Stars** turns on the stars. Their color also sets the tint of the spiral. Light on blocks and the time of day are preserved. Underwater, in the Nether and in the End the sky stays standard.
- For **Aurora**, turn on **Nebula sky** in **Visuals → World**, press the gear and choose **Aurora**. The eye icon hides the main menu and the blur, leaving the panel over the sky. Drag it by its title. Pressing the eye again or closing the panel brings the menu back.
  - In **Style**, choose **Boreal** for mint folds, **Glacier** for blue and violet bands, **Solar** for pink rays, **Horizon** for a faint glow near the horizon, **Twilight** for a pink and blue sky, or **Arctic** for green arcs. Choosing a profile replaces the current aurora settings. **Reset** in the panel restores the chosen profile.
  - Open **Edge**, **Body**, **Top**, **Sky** or **Horizon** to change the color of the lower edge, the middle, the tips of the rays, the sky or the horizon. In the palette, press **Done** to confirm the color. **Reset** in the palette restores only the selected color.
  - In **Light**, change the brightness, halo, softness, ray detail, saturation and starlight. In **Shape**, the **Altitude** slider sets the height of the layer in the world, and **Height** sets its thickness. Width, folds, number of layers and direction can also be changed here. **Motion** offers drift, waves, flicker, tilt, scattering and a pattern variant.
  - While flying you can approach the aurora, pass through it and see it from above. Near folds shift more than distant ones. The galaxy and stars continue below the horizon wherever open sky is visible. Terrain and buildings cover the effect.
  - **Aurora speed** and **Star speed** are independent. **0%** stops the corresponding animation, and **300%** makes it three times faster than **100%**. Changing the style keeps the aurora speed. **Reset** restores the recommended speed of the chosen style. For fine adjustment, scroll the wheel over the slider. While you walk, the sky keeps its direction relative to the world.
- **Particles** adds particles around the player. **Drift** mixes sparks, short trails and crescents. **Rise** lifts lights upward, **Snow** creates a snowfall.
- **Time & Weather** changes the time of day only on your screen. The weather you choose is what you see and hear, and in a local world it really changes. Choose **Day**, **Sunset**, **Night** or **Custom** with its own slider, and **Clear**, **Rain** or **Thunder**. **Default** keeps what the server sends.

- **Atmosphere** brings a season to the Overworld. **Snowfall** and **Blizzard** cover blocks and leaves little by little, and you leave footprints. **Light rain** makes blocks wet and fills puddles. **Autumn** colors every tree in its own tone and lets the leaves fall and lie for a while. The blocks themselves stay as they are, and only you see it. Under a shader pack that runs through Iris on OpenGL the snow and the colors get the light of the pack and move with its leaves. This was checked with Complementary Unbound.
- **Fullbright** lights up dark places. **Gamma** makes everything brighter, **Night vision** has the look of the potion. **Remove darkness effect** keeps the Warden and the bosses from making the screen darker.
- **Motion Blur** softens fast turns. **Blend** mixes the last pictures, **Velocity** follows the direction of the turn, **Hybrid** does both, and **Radial** follows your own speed.
- **Spawner Zone** shows where a spawner puts its mobs: the blocks they can appear on and the ones they cannot.
- **Beacon Range** draws the area of a beacon, also around the beacon in your hand before you place it.
- **Chunk Animator** lets new chunks **Rise**, **Drop**, **Glide** or **Grow** into their place. **Duration** and **Distance** set the movement.

## Studio → Trails

Turn on the **Trails** tile, switch to third person (**F5** by default) and start moving. The trail appears behind your character and gradually fades after you stop. It is visible only on your client.

Click the tile to choose **Ribbon**, **Helix** (a double spiral), **Sparks** or **Wave** (three waves).

- **Solid** sets a single color. In **Gradient**, press **Start** for the color near the back and **End** for the tip of the trail. The button between them swaps the colors. **Rainbow** changes hues smoothly.
- **Lifetime** sets the fade time from 0.2 to 3 seconds. The faster you move, the longer the trail. **Width** adjusts the width, **Height** sets the height above the feet.
- **Opacity** controls opacity, **Glow** the glow, **Speed** the animation speed, **Twist** the twisting, and **Density** the number of sparks.
- Drag the sliders, or use the wheel or the ± buttons. Changes are saved automatically. **Reset** restores the default look and leaves the Trails switch as it is.

## Studio → Auras

Turn on the **Auras** tile and switch to third person (**F5** by default). The settings have two pages. **Energy** holds **Eclipse**, **Inferno**, **Sanctum**, **Tempest**, **Sakura** and **Aegis**. **Creatures** holds **Nocturne**: a swarm of small bats that circle around you in both directions, beat their wings and lean into the turns.

**Core** and **Edge** set the two colors, for the bats those of the body and of the wings. **Radius**, **Speed**, **Opacity** and **Glow** adjust the aura, and **Light on blocks** the light around you. The preview shows every change at once. Only you see the aura.

## Studio → Jump Pulse

Turn on the **Jump Pulse** tile and choose in **Settings → Trigger** when to launch the wave. **Jump** fires at the moment of take-off, **Landing** only at the moment of landing after a jump or fall. Each wave stays in place and follows the steps of the terrain. The effect is visible in first and third person.

Choose a style by its animated preview. **Mosaic** lights up blocks in turn, **Ripple** draws thin rings, and **Solar** sends out rays along the edge of the wave. **Vortex** twists five arcs of light, **Lotus** opens two rows of petals, and **Runes** rotates a geometric ornament. Each style has its own pair of colors, **Core** and **Edge**.

**Radius** sets a radius from 1 to 10 blocks, and **Waves** from one to three waves per jump. **Speed**, **Width**, **Glow** and **Opacity** control the speed, width, glow and opacity. Changes are saved automatically.

## Studio → Wings

Turn on the **Wings** tile and switch to third person (**F5** by default). Choose between **Feathered** wings that beat softly and **Demonic** ones: a bony frame with claws and a skin that fills with air on every beat. Only you see them. An elytra takes their place while you wear one.

Feathered wings are **White** by default. Demonic ones have a **Palette**: eight sets of colors that run from the bones to the free edge. **Accent** ties the wings to the menu color, **Custom** has two colors, for the **Feathers** and the **Tips** or for the **Inside** and the **Edge** of the skin, and **RGB** runs through the spectrum. **Size** changes them from 50 to 160%, **Flap speed** from 0 to 300% and **Flap strength** from 0 to 150%. At 0% speed the wings hold still. **Shine**, from 0 to 200%, sets how strong the gloss is that runs over the wings while they beat and turn. The light of the world falls on the wings, so they are dark at night and bright beside a torch. **Glow** lets them shine by themselves, with a soft light around them and on the blocks nearby. The settings show both kinds of wings with the current colors.

## Studio → Hands

Click the **Hands** tile and choose **Karambit**, **Tanto** or **Stiletto**. The model in the gallery can be rotated with the mouse. The **Spin** button or the **F** key shows the spin. **Equip** turns the effect on. The choice is saved automatically.

In the game, the knife is visible in first person while the main hand is empty. **F** starts a spin with a change of grip and a short inspection of the blade. **Shift + F** keeps the usual swapping of items between hands. If the other hand is occupied, your item stays in it.

While sprinting, the hand holds the knife close to the chest. Three movements alternate in a series of ordinary attacks. An attack interrupts the inspection. The knife is cosmetic and changes neither the inventory nor the attack damage.

The window has three more tabs. Each of them shows the knife with the current values. **Position** moves, turns and scales each hand, for knives, items or both. **Swing** offers **Vanilla**, **Smooth**, **Spin**, **Side** and **Stab** movements for items with their own power and speed. **Motion** sets the camera sway, the walk bob, the sprint tilt, the knife scale and the inspection speed. **Reset** restores all of them.

## Emotes

Press **B** for the cigar emote in your current view. In either third-person view the camera faces your character for a short performance with music. **Shift + B** starts that scene directly from first person. The soundtrack follows the Master and Players volume sliders. Press **J** for the Cage emote in third person. Press **B** again to stop and return to your original view. Swinging, using an item, opening a screen or changing perspective also ends the animation. Only you see it. Your held items stay in their slots.

## Visuals → First Person → Block Outline

Turn on **Block Outline** and aim at a block in first person. A thin outline and a translucent fill follow the shape of the block. In third person, the standard Minecraft highlight remains.

In **Settings**, choose **Custom** to set a separate color. **Accent** ties it to the menu color again. The mod keeps the choice after a restart.

**Smooth Follow** is on by default. When you move the crosshair to another block, the outline glides to it after a short delay. **Follow speed** adjusts the speed of the transition from 25% to 300%. Turn off **Smooth Follow** for instant switching.

Press a preview card to choose a style. The first row has **Outline**, **Stars**, **Plasma**, **Nebula** and **Cobweb**. The second has **Ripple** (circles on water), **Hex** (a pulsing honeycomb), **Aurora** (northern lights), **Bolt** (lightning) and **Matrix** (a rain of symbols).

**Line width** changes the thickness of the outline, **Fill strength** adjusts the fill, and **Effect speed** sets the speed of the pattern. At 0% fill, the outline remains. At 0% speed, the pattern freezes while **Smooth Follow** keeps working.

## Visuals → First Person → Crosshair

Turn on **Crosshair** to replace the standard sight with **Cross**, **T-Shape**, **Circle** or your own drawing. Like the sight of the game, it inverts the colors behind it, so it can be seen on snow and at night. **Dynamic** opens it while you swing, sprint or jump, and **Target tint** colors it over a mob or a player. Length, thickness, gap, expansion, opacity and color can be changed. The attack indicator of the game stays.

**Custom** opens a second window with a field of 21 by 21 pixels. Draw with the left mouse button in any color and erase with the right one. There are also an eraser, a fill, a color picker for a pixel of the drawing, a mirror that repeats every stroke on the other sides, and undo and redo (**Ctrl + Z** and **Ctrl + Y**). **Size** changes the drawing from 50 to 300%. Black does not invert anything, so black pixels cannot be seen in the game.

## Visuals → First Person → Zoom, Freelook and Custom FOV

- **Zoom** brings the view closer while you hold **C**, and the wheel changes how close. **Toggle mode** keeps it until the next press. **Freelook** turns the camera around you with **Left Alt** while you go on in the same direction. Both keys can be changed.
- **Custom FOV** sets the angle of the view from 30 to 150° and the one of the hands from 30 to 130°. Speed, a drawn bow and water change the view only if you leave their switches on.

## Visuals → First Person → Hand Highlight

An outline, a glow and a fill around your hands and the item you hold, each with its own switch. Set the width of the outline, the size of the glow, the strength and the color.

## Visuals → First Person → Swing Animation

Open the gear to preview sword swings. Use **Styles** to choose a swing and its duration, **Curve** for easing and return, **Pose** for keyframes, and **Saved** for your presets. **Vanilla** follows the game. **Combo** alternates three cuts and supports a custom duration. The other eight presets let you edit the pivot, offset and rotation for **Start** and **End**. Hold **Shift** to change both frames together. Drag either dot to change the curve, toggle **Return** to reverse the motion on the second half, or pause and scrub the timeline.

Enter a name and press **Save** to save a preset. Scroll the saved list to see more entries. **Ctrl+Z** undoes an edit and **Ctrl+Y** redoes it. The original Hands 3D switch still controls item animations. Swinging no longer adds a player arm or sleeve to the held item.

## HUD → Inventory

Turn on **Inventory** in the **HUD** tab. The three upper rows repeat the layout of the 27 inventory slots. The lower row shows the 9 hotbar slots. All 36 cells have a background with 4% opacity. The selected slot is highlighted with the accent color. The count is shown for stacks of two or more items.

When all 36 slots are empty, the panel disappears from the game and the chat. Worn armor and an item in the other hand do not affect this. In **Edit layout**, the grid is available for adjustment even without items.

- In the chat, drag the panel by its middle. Change the size with the wheel over the panel, or drag a corner of the frame.
- Through the gear next to **Inventory**, choose **Widget size** for a scale from 50% to 200%, or **Edit layout** to move and resize. In the editor, the **R** key restores the initial position and scale.
- Position and scale are saved separately from other widgets.

## HUD → Potions

Turn on **Potions** to see active effects in one column. Under the icon there is a countdown in minutes and seconds. The last ten seconds are highlighted in red, and endless effects are marked with ∞. When an effect ends, the others take the free space. An empty column disappears.

- The gear opens **Live preview** with the current effects. Click an icon or **Split** to separate an effect, or **Join** to return it to the column. If there are more than four effects, page through the preview with the wheel or the buttons next to the page number.
- Open the chat and drag the group or a separate effect by its middle. Panels snap near the upper and lower edges. To detach a panel, pull it away from the edge.
- **Widget size** changes the scale of all Potions panels. In the chat, the wheel and the corner handles resize only the selected panel. The mod remembers the position and size of separated effects by their type.

## HUD → Armor info

Turn on **HUD → Armor info**. The widget shows only worn items and adapts its height to their number. If all four slots are empty, the panel and the editing frame disappear until armor is put on again. The position is kept. Yellow means 21–50% durability, red means 20% or less. For an item without wear, only its icon is shown.

Open the chat and drag the widget with the left mouse button. Bring it to the upper or lower edge to attach it. Pull it from the edge toward the center and release it where you want it to leave the widget in a free position. While editing, the lower edge is temporarily shifted above the chat field.

The scale can be changed from 50% to 200%. Drag a corner of the frame, scroll the wheel over the widget, or use the **Widget size** slider under the gear next to **Armor info**. Position, attachment and scale are kept between launches.

## HUD → Watermark

A small bar with the logo, title, ping, FPS, player name, coordinates, time and speed. It is made of the same frosted glass as the other widgets and follows **Widget blur**. The logo, the title and the icons move and have the accent color, and the numbers count smoothly to their new values. The settings show the bar itself, and each part has its own button. Drag it in the chat or in **Edit layout**, and change its size with the wheel.

On multiplayer servers, **Ping** measures round-trip time every half second. It uses the player list value until the server replies and falls back to it if replies stop.

## HUD → Media Player

Turn on **Media Player** to see the music that plays on this computer: the cover, the title, the artist, moving bars and the position in the song. The card slides in when music starts and leaves when it stops. Open the chat to unfold it. Then it has buttons for the previous song, pause and the next song, and a bar to seek in the song.

It knows Spotify, YouTube Music, Apple Music and other players, and songs in a browser. Videos that are not music are left out: a browser counts with an album, an official channel of an artist, an "official video" or a title such as "Artist - Song" on the channel of that artist. **Any video** shows everything that a browser plays. **Cover**, **Artist** and **Bars** can be hidden. Windows itself reports what plays (Windows 10 version 1809 or newer), and the track information stays local by default.

Drag the player to the top edge or attach it below a widget pinned there for **Top notch**. The player stays expanded during playback and pauses, whether it sits above or below the watermark. Open chat to use the buttons or scrub. Enable **Compact** for a single row with controls that unfold in chat. Switch **Top notch** off to keep the regular player at the same anchor. The expanded player's width follows the visible lyrics. Other pinned widgets also curve into the screen edge.

For synchronized lines on the right, place a UTF-8 file named `Artist - Title.lrc` in the game's `config/lyrics/` folder. Use the names reported by Windows and replace characters forbidden in filenames with underscores. Each line starts with a timestamp such as `[00:12.50]`. With **Online · LRCLIB** enabled, the player can send the artist and track title to [LRCLIB](https://lrclib.net/docs) when no local file exists. The player uses the narrower layout when no matching timed text is available. The whole line glides into focus at the timestamp, even when the file contains enhanced LRC word tags. Wrapped lines move together. **Lyrics delay** offsets the text for all tracks in 50 ms steps from −5 to +5 seconds. Move it left if lyrics arrive late or right if they appear too early. The playback position is unchanged.

## HUD → Scoreboard

Replaces the two sidebar backgrounds with one frosted glass panel. Minecraft still draws the title, rows and scores in their original positions using the server's colors and fonts. Adjust **Padding** and **Corner radius** in the live preview. The glass stays dark in both themes for contrast with Minecraft's white text and follows **Widget blur**.

## HUD → Cooldowns

Items that cannot be used yet, such as ender pearls, shields and wind charges, with the time that is left. When one is ready again, it flashes and leaves. The widget can be moved, resized and attached like the others.

## HUD → Enchants

**Numeric levels** writes the levels of enchantments as numbers. **Highlight** colors the enchantments you choose in every tooltip.

## HUD → Smooth UI

**Smooth hotbar** makes the selection glide between slots, and **Smooth chat** slides new messages in. Both have their own speed, and the settings show them at work.

## HUD → NameTag

A glass tag above your character in third person and above other players, with the logo, the name and the health. Choose in the settings whose tag is shown, and change the scale, the height and the distance. The tracker uses the server player list or a chat session to distinguish players from shop NPCs. It skips formatting-only profiles and sneaking players. Nearby server labels that repeat the player's name are hidden while the glass tag is visible.

## HUD → Notifications

Cards in the corner tell which feature was switched on or off and which armor piece is about to break. Their duration, number and scale can be changed. **Position** opens the screen with example cards: drag them where they should appear, or hold **Shift** to align or attach them. The settings play an example with the current values, and **Send test** shows it on the screen.

## Arranging the widgets

In chat or **Edit layout**, drag a widget to any point along a screen edge to pin it. A corner pins both axes. Drag inward to release it or leave it anywhere in the middle. Resizing keeps the pinned edges in place. The chat input temporarily lifts bottom widgets.

Hold **Shift** while you drag one: lines appear through the middle, the thirds and the edges of the screen and along the other widgets, and the widget is drawn softly to the nearest ones.

Bring it to a side or a corner of another widget and let go, and it stays attached: it moves together with the other one and makes room when that one grows. A small chain between the two separates them again. Attached widgets flow together into one piece of glass, and each keeps its own size.

## Configs

Click the animated teal layers beside the sun or moon at the top of the menu to open **Configs** from any page. A config is a snapshot of your visual effects, the accent color and the HUD layout, with the media player, the totem and the swing animation. Enter a name below and press **Save**. Up to 64 configs live in `config/nova-visuals-configs.properties`.

Click a config on the left to look at it. The large preview on the right is a valley of blocks with the time, the weather, the fog and the nebula sky of that config. The widgets stand where they will be, drawn in simple shapes and in the accent of the config. Below are the icons of all features that it turns on; wings, kill effects and shaders are only shown there. The buttons belong to the chosen config and change with what they have done:

- **Apply** uses the config. It then becomes **Undo**, which brings back the settings from before, until you change something else.
- **Create code** makes a code for other players and becomes **Copy code**.
- **Share** opens your friends, with a **Send** beside each name. In a conversation, press **Share**, choose a config and press **Send**.
- **Update** replaces the config with your current settings, after a second click.

The pencil in a row gives the config another name, the trash icon removes it after a second click. To get a config from a code, put it into the field at the bottom and press **Add**. The whole message with the code works too. Adding only saves a copy, it does not change how your game looks.

Saving and applying work while signed out. Sign in to **Friends** to create, add or send a config.

The Friends service stores the name and visual settings. Anyone signed in with the code can retrieve them for 90 days after the last share. Removing a local copy leaves existing codes and other players' copies intact. Accounts, key bindings, commands, private markers, language, custom image files and menu preferences stay local.

## Settings → Widgets

**Outline opacity** sets how clear the outline of all widgets is. **Merged** or **Separate** decides whether attached widgets flow together or keep a gap. Three small widgets show the result.

## Settings → Title color

The logo, the name and the version at the top of the menu are violet. **Accent** gives them the accent color of the menu, **Violet** brings the violet back. The choice is kept between launches.

## Settings → UI sounds

The menu, the switches and the notifications have quiet sounds. The settings offer six sound packs, each with the shape of its sound, a volume and a button to listen to every sound. **Sound effects** turns all of them off.

## Updates

While the game runs, the mod checks the releases of this repository every five seconds in the background. When there is a newer one, a window in the upper right corner shows what is new. Press **U** to update or **N** to do it later. In the pause menu, the buttons can also be clicked.

The bar shows the download. The new version then replaces the old one without a restart, and settings are kept. The file in `mods` is replaced after the game closes, and the previous one stays in `config/nova-visuals-update`. New features that connect to other places in the game are put into the running game as well. Only a release that changes the mixins themselves turns on after the next start, and the window says so.

To publish a version, raise `version` in `src/main/resources/fabric.mod.json`, run `build.ps1` and create a release with the tag `vX.Y.Z` and the file `nova-visuals-X.Y.Z.jar`. Lines of its description that start with `- ` appear in the window.

## Frosted glass and the training map

**Settings → Widget blur** changes the strength of the blur under the widgets in both themes. The initial value is 60%. At 0%, a translucent panel remains. The “−” and “+” buttons change the value by one percentage point. The setting is stored in `config/nova-visuals-hud.properties`.

Turn on **Combat → Enemy tracker** and open **Singleplayer → Nova Training Grounds**. The arena has five motionless training players with different gear. Come closer, aim and hit. One counted hit takes 4 HP. After 12 seconds without hits, health is restored. After a defeat, the opponent returns in about 2.5 seconds.

For another profile, unpack the [map archive](maps/Nova-Training-Grounds.zip) into `game/saves`. The `Nova Training Grounds` folder must contain `level.dat` and `nova-training-v1.marker` side by side. The mod creates the training players locally and only on the marked map. Opening the world to LAN removes them until you enter it again.

## PvP arena

Open **Singleplayer → Nova PvP Arena**. The opponent, Rival, wears diamond armor. He attacks, runs, jumps, lands critical hits and retreats to eat a golden apple. His hits knock you back but take no health. Your hits deal normal damage. After dying he returns in about 2.5 seconds. A netherite set and an enchanted sword are given on the first visit.

**Nova PvP Arena Easy** is the same arena with a weaker opponent: he aims slowly and roughly, hits less often, sometimes freezes, lands no critical hits and eats no apples.

For another profile, unpack the [map archive](maps/Nova-PvP-Arena.zip) or the [easy map](maps/Nova-PvP-Arena-Easy.zip) into `game/saves`. The opponent is created by the mod, and only in a world with the file `nova-pvp-v1.marker` or `nova-pvp-easy-v1.marker`.

## Single-file installation

For a Minecraft 26.3 profile with Fabric Loader 0.20.1 and Java 25, a single file, `nova-visuals-X.Y.Z.jar` from the latest release, in `game/mods` is enough. Fabric API, WorldEdit and other mods are not required. They take no part in starting the menu. All textures and animations are inside the JAR. The profile may have its own additional mods.

The regular build uses Fabric Loader. The experimental build `./build.ps1 -Standalone`, for a separate launch through the JVM, is not needed in this profile and is not installed together with the Fabric version.

## Controls

- By default, right Shift opens the menu from the title screen, from pause or during the game. Esc or pressing the assigned shortcut again returns to the previous screen.
- In the world, you can keep walking, jumping, sneaking and sprinting while the menu is open. The mouse belongs to the menu, so the view does not turn. While you type in the search or in a color field, the player stands still.
- The left mouse button or the ↑ ↓ arrows switch between Home, Player, Visuals, HUD, Combat, Helper, Studio and Settings. Visuals has the subtabs World, Players and First Person. Settings is fixed at the bottom of the sidebar above FPS and GPU and stays available during a search.
- The tab highlight keeps its width and stretches softly along the vertical. The transition takes 550 ms. When you switch quickly, the motion continues from the current shape. The World and Settings rows appear one after another.
- In the upper right corner of every tab, the sun turns on the light theme and the moon brings back the dark one. The circular transition takes 550 ms. Clicking again reverses the direction.
- Move the cursor over a row in World, Appearance or Shortcuts and hold it there for 1.5 seconds. A description appears near the cursor and follows it within the row. When the cursor leaves the row, the hint fades out smoothly.
- To find a setting, press / and type its name. Ten results are shown at once. If there are more, scroll the wheel, drag the bar on the right or press ↑ ↓.

## Combat → Enemy tracker

Turn on Enemy tracker and aim at another player. The card shows their skin, name, HP, armor and the items in their hands. The health bar has moving diagonal stripes in the accent color. When the player gains absorption, a gold segment appears ahead of their HP. As they heal, the accent color fills it in. The gold number near their name shows how much absorption remains, even at full health. The accuracy of HP depends on the data the server sends to the client.

When the server confirms the damage you dealt, a Target label slides out above the card. The target stays pinned for 60 seconds after the last hit. Hitting another player changes the target. When the time is up, the label hides, and the card fades out smoothly if you have already aimed away. If the player dies or disappears from the client world, the pin ends earlier.

Press the gear of **Enemy tracker**. The settings window can be dragged by its title. To return to the Combat tab, press Esc or the cross, or click outside the window.

- **Widget size** changes the size of the card from 50% to 200% regardless of the menu scale.
- If Enemy tracker is on, the editor can be opened right in the chat. Scroll the wheel over the widget or drag a corner of the frame. To move the card, drag it by its middle. Outside the card, the wheel scrolls the chat. Changes are saved when the chat closes.
- Without a target, the chat shows a sample card, and during a fight the current target. The widget and the editor use the Nova Visuals theme.
- **Widget position → Edit layout** opens a sample card. Drag it with the mouse. Drag a corner of the frame or scroll the wheel to change its size.
- **R** restores the initial position and the 100% scale. **Esc** or **Enter** saves the changes and returns to the menu. HUD settings are stored in `game/config/nova-visuals-hud.properties`.

## Combat → Constellations

Turn on **Constellations** and hit an enemy. A strong hit can light several stars at once as the enemy loses health. If the server hides health, each confirmed hit still adds a star until the figure is full. Streams of light join the stars as they follow the enemy, stretching out when they run and gathering again when they slow down. Healing draws the stars back one by one. A kill completes the figure and sets it off in a burst of light, even after a single hit.

**Settings** has three styles, **Astral**, **Nebula** and **Zodiac**, each with its own pair of colors. The sliders control size, number of stars, lifetime, speed, glow, light on blocks and opacity. **Light on blocks** sets how strongly the stars light the blocks nearby. The light is stronger at night and weaker by day.

## Combat → Shatter

Turn on **Shatter** and hit an enemy. Each hit cracks them like glass, right where it lands. The less health they have left, the denser the cracks, and when they heal, the cracks close again. A kill freezes the body for a moment and breaks it into glass shards that keep its colors, fall, bounce off blocks and fade away. The cracks and the shards glow softly and light the blocks around them.

The settings have three styles, **Crystal**, **Prism** and **Molten**, each with its own two colors. You can choose between all enemies and players only, and set the number of shards, the burst force, the speed, how long cracks and shards last, the glow, the light on blocks and the volume of the kill sound. The effect is visible only to you.

## Combat → Execution

When you kill a player, your character steps up, holds a Desert Eagle to the temple and shoots. **Cinematic** shows it from the side, **First person** from your own eyes, either **Face to face** or **From the side**, and **My camera** leaves the camera to you. Choose the finish of the gun, switch off **Blood**, **Slow motion** or the flying helmet, and set the speed, the volume and how long the traces stay. With **Stop when hit** the camera comes back at once when somebody hits you. Only you see and hear it.

The model of the gun is [Desert Eagle](https://sketchfab.com/3d-models/desert-eagle-cabde59f5cf24effaf80536e35d04e95) by [ELIZION](https://sketchfab.com/ELIZION), [CC BY 4.0](http://creativecommons.org/licenses/by/4.0/), adapted for the mod. The recordings are CC0, and their sources are in [SOURCES.txt](src/main/resources/assets/nova_visuals/sounds/execution/SOURCES.txt).

## Studio → Kill Effects → Ryoiki Tenkai, Rasengan, Chidori and Hollow Purple

Four short anime films after a kill. Only one kill effect can be on, and switching one on switches the others off, Constellations and Shatter as well. Only you see and hear them.

- **Ryoiki Tenkai**: you fold your hands and open the domain of Sukuna. A red night, a storm of cuts, and your enemy falls apart and burns.
- **Rasengan**: a shadow clone helps you to wind up the ball. You run and drive it into your enemy, who flies away.
- **Chidori**: you look up, your eyes turn into the Sharingan, and you run with a hand full of lightning and drive it through your enemy.
- **Hollow Purple**: a blue and a red ball melt together like two drops. A purple star burns at your hand, and you shoot it through your enemy.

Each one has the views **Cinematic**, **First person**, **My camera** and **From behind**, a full and a short length, and its own size and volume. With **Stop when hit** the camera comes back at once when somebody hits you. Chidori and Hollow Purple have very bright flashes, and **Bright flashes** switches them off. **Blood** switches off the blood of Hollow Purple.

Most of their sounds are clips of the anime Jujutsu Kaisen and Naruto or clips without a licence. They are not free, and the rights belong to their owners. The list is in the SOURCES.txt of each folder in [sounds](src/main/resources/assets/nova_visuals/sounds).

## Visuals → World → Boss Bars

The texts and bars at the top of the screen get a look that can be read on every background. **Text** and **Bar** can be switched off one by one, and with both off neither ours nor the one of the game is shown. **Original** keeps the look of the game.

## Visuals → First Person → View Model

Moves, turns and sizes the item in your hand. Open the chat and drag the item: the left button moves it, the right button turns it, **Shift** with the right button tilts it, the wheel changes its size, **Shift** with the wheel its distance, and the middle button puts it back.

## Combat → Pearl Helper

Turn on **Pearl Helper** and take an ender pearl in either hand. A line runs from the pearl along its real path to the block where it will land, and a marker lies on that surface: **Rings**, **Vortex** or **Sigil**, with its own size and spin. The path counts gravity, drag, water, your own movement and everything alive in the way. The part behind a hill stays faintly visible. While the pearl is on cooldown, the line is dim.

A thrown pearl leaves a trail of light and sparks, and a thin line shows the rest of its path. Where it lands, there is a burst, and a beam in the accent color rises to the sky. It fades smoothly after 2.5 seconds. On the minimap, a line runs from you to the landing place (or from the previous pearl, if you throw several in a row), and the map glides there and zooms in a little, then returns.

The settings have three styles of the line, **Comet**, **Helix** and **Dots**, the accent color, your own one or **RGB**, light split by a prism: a red, a green and a blue ray that weave around each other and shine white where they meet, switches for the beam and the minimap, **Beam on throw**, which raises the beam as soon as the pearl leaves the hand, and sliders for the width and opacity of the line, the glow, the light on blocks, the animation speed and how long the marker lasts. The effect is visible only to you. The game adds a small random deviation to every throw, usually a few tenths of a block, so the line in the hand shows the middle of it. After the throw, the path is exact. Some servers do not allow mods that show a trajectory: check their rules.

## Combat → Prediction

Turn on **Prediction** and draw a bow, hold a loaded crossbow or take a trident, a splash potion, a bottle o' enchanting, a wind charge, a snowball or an egg. A line shows the way it will fly, and a mark lies on the place that it hits. The way counts the power of the bow, gravity, drag, water and your own movement, and a crossbow with Multishot has three lines. **Target box** marks the player or the mob that stands in the way, and **Distance** shows how far it is and how long the flight takes. Ender pearls belong to Pearl Helper and have the line here only while that one is off.

The line is a **Line**, **Dashes** or **Dots** with its own width, opacity and color. The game adds a small random deviation to every shot, so the line shows the middle of it. Some servers do not allow mods that show a trajectory: check their rules.

## Combat → Custom Hitbox

The boxes of players, mobs, items and everything else in your color, as a **Box**, only its **Corners** or a **Soft** light from the edges. **Look line** shows where somebody looks, and **Light up on aim** makes the box under the crosshair brighter. The boxes are exactly as large as in the game: only the look changes, not what you can hit. Nothing is shown through walls or around invisible players.

## Combat → Target ESP

Marks your target with moving light: **Ghosts**, **Circle**, **Square**, **Orbit**, **Rings**, **Ribbons** or **Outline**. The light falls on the blocks around, and **Light on blocks** sets how strongly. **Hit animation** answers every hit with a movement of its own in each style. Without it the effect only swells a little. **Pinned** marks the target of Enemy tracker, **Players** and **All** whoever you aim at.

## Combat → Fake Player and Mace Helper

- **Fake Player** puts a player in front of you that only you can see, to try the effects of a fight alone. Choose the armor and the distance. **Move here** places it anew.
- **Mace Helper** shows below the crosshair how hard your mace would hit right now, and writes the damage of a smash into the chat if you want.

## Helper

Small helpers for playing on servers. Each one sends only what you have written into its window, with a pause between two commands. Some servers do not allow automatic commands or mods like these: check their rules first.

- **Auto Command** repeats a command or a message by a timer. **Key Command** sends up to four of them by keys.
- **Auto Fix** sends the repair command when a worn item is almost broken or by a timer. **Auto Heal** sends the healing command at the health you choose. **Auto Sell** sends the command of the buyer when the inventory is full and puts the items you have chosen into its window.
- **Auto Set Home** sets a home after a teleport, in a new world or by a key.
- **Auto Sprint** runs without the sprint key on land, in water and in flight.
- **Coord Dropper** sends your coordinates to the chat or copies them, by a key.
- **Cart Finder** shows the way to minecarts, chest minecarts and monuments that your game already knows.
- **Hit Counter** counts your hits in a row and shows the distance of the last one.
- **Item Radius** draws how far the item in your hand works.
- **TNT Timer** shows over lit TNT how much time is left. Blocks that lie close together share one card.
- **PvP Save** keeps you from leaving the server or using the commands you name in the middle of a fight. Do it twice to leave anyway.
- **Quick Report** adds a button to the death screen that reports your killer.
- **Region Helper** draws the borders of a region after the server has told them, for example with `/rg info`.

## Studio

**Studio**, above **Settings** in the menu, opens with four cards by a lake at sunset: **Cosmetics**, **Kill Effects**, **Emotes** and **Totems**. Click a card to open its page, and **Studio** in the menu to come back. The glass of the cards follows **Widget blur**.

**Totems** changes how the Totem of Undying looks for you: in the hands, in the slots, on the ground, in item frames and when it saves you. Choose a ready one from **Memes** or **Mobs**, add your own picture, or draw one on 32 × 32 pixels. The server and other players do not see it.

**Cosmetics** is a round mirrored room with your character in the middle, which fills the whole page. **Trails**, **Auras**, **Jump Pulse**, **Wings** and **Hands** have a tile below. The switch on a tile turns the effect on, and a click on the tile opens its settings next to the character, who shows every change at once. These five features are only here, not in the other tabs. The search shows them as small stages, and a click lets the stage grow into the Studio with the settings already open.

Drag to turn the camera around the character, together with the whole room, and scroll to come as close or go as far away as you like. **Stand**, **Walk**, **Run** and **Jump** choose what the character does. With **Control** you walk through the room yourself, with the keys of the game: W, A, S and D, Space to jump and Ctrl to run, while the mouse still turns the camera. The buttons next to them turn the camera around slowly, show the other side, reset the camera and open the settings of the room.

The window with the settings can stand anywhere. The character and the controls glide to the free place beside, above or below it, and the settings of the next tile open where you have put the window.

The room follows the **Accent** of the menu. **Palette** has eight pairs of colors, **Custom** has your own colors for the **Background** and the **Light**, and **RGB** runs through the spectrum. **Brightness**, **Clouds**, **Wall light**, **Stars**, **Star size**, **Movement**, **Wall reflection**, **Floor reflection** and **Room size** change the rest.

## Settings

- Menu scale changes the scale of the menu within 70–100%. Press a mark or drag the handle. The size changes when the mouse button is released. The − and + buttons or the ← and → arrows change the scale by one percentage point.
- Accent color opens the palette. The lower strip sets the hue. In the rectangle, moving right increases saturation, and moving up increases brightness.
- For an exact choice, enter six HEX digits or R, G, B values from 0 to 255. Tab switches fields. The copy button near HEX copies the color. Ctrl+V pastes a code with or without #.
- Done, Enter or a click outside the palette saves the changes. Esc or × cancels them. Reset restores the default accent #A054FF.
- The choice is stored in the profile's `game/config/nova-visuals.properties`. The initial values are 94%, #A054FF and the dark theme. A file that still has the first color of the versions up to 0.5.9, #C989FA, gets the new one once; every other color stays.

### Shortcuts → Menu shortcut

Press the current key. On the on-screen keyboard, the first click replaces the previous binding, and the following ones add or remove keys. You can also press a combination on the physical keyboard. The keys work together. Left and right modifiers are distinguished.

More keys adds the numeric keypad. Compact returns to the compact layout and keeps the selection. Clear clears the selection, Reset selects right Shift. Press Save to save. Esc, × or a click outside the keyboard closes it without saving. To assign Esc, select it with the mouse.

If the system intercepts the chosen combination, close the game and rename `game/config/nova-visuals-shortcut.properties`. After the next launch, right Shift works again.

## Building

In PowerShell 7, run `./build.ps1 -Jdk 'C:\path\to\jdk-25'` from the project root. By default the script uses JAVA_HOME or a local JDK 25 from the Codex environment. Libraries are taken from the already installed version 26.3 in NOVA Utilities. If needed, the `-Minecraft` parameter points to the root that contains the versions and libraries folders.

The script creates the background and writes `build/nova-visuals-X.Y.Z.jar` with the version from `fabric.mod.json`. To check the text mask, run `./build.ps1 -Check NavigationMask`. The full set of checks is turned on separately with `-Check Full`. The script does not update the installed mod automatically. The installation place in the profile is `game/mods`.

The rules for changes, performance limits and measurements are in [AGENTS.md](AGENTS.md).

## Logo and typography

[NovaMark.java](src/main/java/nova/visuals/NovaMark.java) stores the Nova mark on a 32 × 18 grid. The colors are chosen separately for dark and light backgrounds. During the build, transparent PNGs of both variants are created in the build folder.

[Poppins](https://fonts.google.com/specimen/Poppins) is embedded in the JAR together with the [SIL OFL 1.1 license](src/shared/nova/visuals/fonts/OFL.txt). Regular is used for descriptions, Medium for navigation, SemiBold for headings, and Bold for the name Nova Visuals.

## How similar menus work

The [Fantasy page](https://fantasyvisuals.cc/) shows the look of Visuals → World. The page does not confirm the implementation language of the menu or the loader. Below are other open projects and their technical solutions.

| Example | How it works | What is useful for Nova |
|---|---|---|
| [Fabric 26.3 · Custom Screens](https://docs.fabricmc.net/26.3/develop/rendering/gui/custom-screens) | A custom Screen receives its dimensions in init and passes graphics to the game in extractRenderState. | A separate window over the game, input handling and returning to the previous screen. |
| [Vellum · notes on the 26.3 GUI](https://github.com/MaxLeiter/vellum/blob/main/docs/MC_26_3_GUI_API.md) | Describes blit, textures, layers, clipping and shaders. [Vellum](https://github.com/MaxLeiter/vellum) supports HTML, CSS and JavaScript for Minecraft screens. | Can serve as a base for complex layouts. The current version of Nova uses only its own Java code and the standard way of drawing textures. |
| [Glintwein](https://github.com/xtrafrancyz/glintwein) | An MSDF atlas stores distances to letter outlines. A shader restores a crisp edge at different scales. Similar draw commands are grouped. | Useful for a scalable HUD and frequent text changes. The listed builds include 26.1.2. |
| [Blaze3D Render Kit](https://github.com/Dotoryy/blaze3d-renderkit) | In the version for 26.2, shaders compute the distance to the edge of a rounded panel. Blur and glow have separate passes. | A reference for future animations, needs adapting to 26.3. |
| [NVGRenderer](https://github.com/Noamm9/NVGRenderer) | Wraps NanoVG to draw vector elements, text and images in Fabric 1.21.11. | An example of another way to get smooth outlines. The dependencies are meant for another version of the game. |
| [OneConfig](https://github.com/Polyfrost/OneConfig) | Has an editor for the position, size and look of HUD elements. | A model of how to separate widget editing from normal play. |

## Decisions behind this design

[KeyboardMixin.java](src/main/java/nova/visuals/mixin/KeyboardMixin.java) listens for right Shift in Minecraft. [NovaScreen.java](src/main/java/nova/visuals/NovaScreen.java) converts screen coordinates to the coordinates of the 2150 × 1400 layout. [Menu.java](src/main/java/nova/visuals/Menu.java) draws outlines and Poppins text through Java2D. [Contours.java](tools/Contours.java) generates the black background with graphite topographic lines during the build.

[MenuTextures.java](src/main/java/nova/visuals/MenuTextures.java) stores the textures of both themes and updates the tab highlight and the theme icon separately. [RevealSlice.java](src/main/java/nova/visuals/RevealSlice.java) opens the new theme inside a circle through the Minecraft graphical interface. The radius follows the curve `cubic-bezier(0.25, 0.03, 0.11, 0.91)` over 550 ms. The position of the circle is computed from the time of every game frame. The menu sets no FPS limit of its own.

The switches use a separate narrow texture. [Toggle.java](src/main/java/nova/visuals/Toggle.java) reproduces the motion of the compact BANGTool switch from rra_ultra.lua. A spring controls the position and stretching, the color smoothly approaches its final value, and turning on starts a short wave. When nothing changes, the game shows the ready textures again. This suits static settings. For constantly moving widgets, it is better to draw the changing parts separately through the [HUD API](https://docs.fabricmc.net/26.3/develop/rendering/hud), so that the whole panel is not uploaded to the graphics card again.

The [26.3 rendering documentation](https://docs.fabricmc.net/26.3/develop/rendering/basic-concepts) explains why one should work through the game's graphics layer with support for OpenGL and Vulkan. Nova passes the texture through GuiGraphicsExtractor. Tested on OpenGL at 1440 × 900 and 1280 × 720. Vulkan has not been tested.
