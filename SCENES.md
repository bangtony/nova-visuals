# Scenes & Specialized Pages

Read this only when working on block scenes, Title Screen, Studio, Friends lobby, Shader Editor, Atmosphere weather, Execution kill scenes, or shader-pack integration. For regular cards, windows, HUD widgets, and colors, see [STYLE.md](STYLE.md).

## Studio

- Everything the character wears lives only here, as a tile (`Studio.NAMES`), and not as a card on another page.
- The scene fills the whole page below the line of the header, up to the outline of the pane. Nothing of the page shows around it.
- The camera turns around the player, and everything in the room turns with it: the stars, the clouds, the light and the mirrors. The wall shows the player once at most.
- The player and the controls are always in the free place beside the window of the settings (`Studio.arrange`). They glide there, and nothing jumps.
- A ribbon has no cut ends and does not fold, whichever way the camera looks.
- A cape is cloth (`Cloth`): thin, with uneven folds, a hem and faint marks of wear. It hangs, swings and catches a light breeze by the motion of the player, and never stands still like a board. A new style is only a pattern on it.
- A picture of the player goes on a cape through `CapeArt`. It keeps its proportions unless the player asks for something else.
- The search shows a feature of the Studio as a card (`Menu.studioResult`), all other results stay plain. The icon stands on a tile and the words are in line with the other results. At the right end is a drawing of the thing itself in its colors (`StudioCard`), and a few stars drift around it. A new cosmetic needs a drawing there. A click lets the card grow into the Studio.

### The first page

- The Studio opens with four cards (`StudioHub`, page `Menu.HUB`): cosmetics, kill effects, emotes and totems. `HubStage` draws them in front of a samurai lake at sunset (`StudioLake`), which shows everything once more in its water. `HubPaint` paints the words, `HubArt` the voxel pictures.
- A card is glass: it blurs what is behind it as strongly as **Widget blur** says (`SceneLight.frost`), and is a little clearer at its top. The highlight under the pointer breathes, flows and leans to the pointer (`hall_card.fsh`). It stays moderate.
- Opening a page: the card itself is stretched to the frame of the page (`StudioHub.stretch`), and both fade into each other while they have the same size. Closing is the same way back, so the card can be seen long before the frame has its size. The words of a card that gets covered go away, because they lie above the picture.
- What stands on a card shows what its page does. Cosmetics: the player with the white wings of the Studio. Kill effects: a zombie that Rasengan, the cuts of Ryoiki Tenkai, Chidori and Hollow Purple hit in turn (`HubStage.enemy`); it falls apart into its pixels and comes back. Totems: the chosen one with others around it.
- The dancer of the emotes has elbows and knees (`HubDance`, `studio_bone.vsh`). Its text table has one pose for every tenth of a second, and one more between them where a move is fast, as directions of the bones seen from the front. A curve runs through them. Every piece of an arm comes out of the one before by the shortest turn: an axis for the elbow, taken from the two bones, flips when the arm is almost straight, and the arm jerks. The feet are put on the ground by the code. Compare a change with the scene `hubdance`, which shows every pose at its time, not only the ones in the table.
- `writeTransform` compares with the last object it got: give every part its own matrices, or all of them are drawn in one place.

### The page of the totems

- `TotemStudio` holds the page, `TotemStage` draws it in a grove (`TotemGrove`), `TotemPaint` the cards, `TotemCanvas` the drawing. A totem is a picture of 32 x 32 pixels that are there or not. The ready ones are in `totems/totems.png`, whose second row marks the pixels that take another color.
- The ring runs on a spring that never passes its place, and stops on the way it was pushed. The camera follows only the pointer. A camera that leans along with the ring has to come back afterwards, and that looks like a jerk. Check with `totemturn`, which prints both.
- A click on All lines all totems up in rows, and a second one goes back to the ring, like the button in the lower bar. The other groups keep what is open. Check with `totemall`.
- `TotemItem` puts the chosen one into the game: hands, slots, ground, item frames and the moment it saves the player, with particles in its colors. A totem with its own name or model data from a server keeps its look.

### The page of the kill effects

- The Studio has four pages, and the capsule in the line of the header changes them. The second one holds every kill effect (`KillStudio.NAMES`). A new kill effect gets a card there, a place in `KillDuel` and in `KillStage`, and has no card on another page. The search and the starting page lead into the Studio (`MenuSearch.KILL`).
- The effect is drawn by the code of the world, on a fight that never stops: hits, a death, and the next enemy. A click on the enemy is a hit.
- The button with the name of the place goes through them: the arena below an eclipse (`KillArena`), a grey test room (`KillRoom`) and a courtyard at night (`KillDojo`). The next place is built first, then the picture becomes dark and comes back. A new one needs a number in `KillStage`, light values there and in `arena.glsl`, and nothing higher than the knees within 8 blocks around the middle, where the camera goes.
- A style that keeps the body whole (`ShatterRenderer.infall`) draws the lens, the body (`INFALL`) and then the light around it (`AIR`: seal, sword, sparks). `Burst.y` tells the body which texture there is: 1 the skin of a player, 2 the texture of a mob, 0 only the last picture. The lamps on blocks read a second copy (`Glass.glow`). The styles that break it take their paths from `ShatterFlight.wander`, which has to stay equal to `shatter.vsh`.
- Every place shows the hits in its floor: rings of light, the lines of the grid, a circle of ink. A death runs through it as a wave. The things of the test room stand still.
- Light and shadow of a place reach the players, the shards and the body of Execution as well. A body that is brighter than its place looks pasted in.

### The page of the emotes

- A theatre out of whole blocks (`EmoteTheater`, `STAGE` in `arena.glsl`, drawn by `EmoteStage`) in which the player performs. It has to look like something that was built in the game: every block shows its whole picture, corners are dark as in the game, curves are steps. The hall with its villagers is a part of the mesh that is only drawn in first person. The curtain (columns of wool in the color of the menu) opens with the page. A change of the emote happens in the dark. The emote in the eyes of the player turns the camera around, into the hall.
- `EmoteStudio` holds the clock, the camera and the controls. The emotes are cards on the left, the wheel on the right is the real one and takes them by drag and drop, the time runs below the stage. A part that a window covers fades out, and the scene moves into the free part.
- The body, the props and the hands are drawn by the code of the world (`Emotes.Stage`), for any second of the emote. A new emote needs a place in `EmoteStudio.EMOTES` and its length in `Emotes.Stage.length`.
- The ring of redstone lamps on the wall shows the wheel: the lamps of one place burn together, and the brightest ones hold this emote.
- The arms of an emote also turn around their own height. Only the `TURNED` body reads that from the matrix, the others use this number for something else.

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
- Shadows and bounced light have no grain, neither in the shade nor on lit surfaces. `sunlight.glsl` and `scene_light.glsl` do this: smooth comparisons of four texels (`textureGather`), a fixed pattern of 4 x 4 pixels that `scene_calm.fsh` removes exactly, and a comparison that follows the slope of the surface, so that nothing shadows itself. Never turn the points by a random angle per pixel. A shader that includes `sunlight.glsl` needs `#extension GL_ARB_gpu_shader5 : require`. Check a face and trousers three times enlarged.
- Light that comes back from a surface is spread wide before it lights anything (`WIDE`, `WIDER`, `WIDEST` in `SceneLight`), and only between points of the same plane. Otherwise the boards or the wool of the ground lie as blotches and bands on trousers and walls. Corners (alpha) stay sharp. A gap finer than one pixel of the picture throws no shadow, it would become a row of dashes.
- A surface under colored light keeps the brightness of its grain but not spots of another hue. Painted edges are never cut by a random number per pixel.
- After every change of the light look at all places from far and close: `Run-NovaMenuBench.ps1 -Scenes grain`.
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

## Loading screen

- `Loading` replaces the red screen at the start and at every reload of the resources. It is dark in both themes, and its color is the accent.
- The user has chosen exactly this motion, keep it: two lights draw the outline of the logo, its color rises like in a glass, the letters of the name come up one by one, a thin bar opens from the middle, two comets fly around the logo. Then everything fades, and the menu opens softly from the middle. No stars that rush past, no large stars, no rings, no flight through the logo.
- It never stands still. `LoadingSteps` cuts the work of the game into parts of 6 ms and draws in between. A new long part gets a `Loading.pulse()` of its own; `Run-NovaStart.ps1 -Measure` finds it.
- The window of the game starts maximized (`Loading.begin`), except in full screen.

## Joining a world

- The loading screen of a world (`LevelLoadingScreen`) keeps the scene of the title screen to its end. The world behind it is only half there and never shows.
- A world starts before the click (`Ahead`): in the list the one under the mouse, else the selected or the first one, in the menu of a new world the new one. The server is ours, stands still without a player, has already greeted the player and loads the land as far as the player sees (16 chunks at most). Order matters: place of the player, animals there, then the rest.
- Nobody may notice a world that was not chosen: while it is in `Ahead.nobodys`, nothing of it is written (`aheadSaves`, `aheadChunks`, `aheadEntities`, `aheadSections`, `aheadData`). A folder of a new world has the mark `nova-ahead.txt` until the click; only folders with it and without `level.dat` are deleted.
- Worlds with a question before them (backup, experiments, other version, symlinks) go the way of the game. So does everything when `Ahead` fails.
- `Joining` shortens the rest: classes, registries and recipes once in the menu, terrain programs behind the loading screen, packets between two ticks, the save after the join and not before. The last picture of the menu stays up to 0.5 s, then the loading screen comes.
- After a change here: `Run-NovaStart.ps1 -World -Changes` (cancel, other seed, last changes, delete, saved blocks, exit), then the times below in BENCHMARK.md.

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

### Ryoiki Tenkai

`Sukuna` holds the settings and the clock, `SukunaScene` the plan (times, poses, cameras), `SukunaCut` the cut body, `SukunaStorm` the cuts in the air, `SukunaStage` draws all of it.

- There is no shrine in it, by the wish of the user.
- Four views: cinematic, first person with the own hands in sight, the own camera, from behind. The first, second and last one replace the whole world with the domain, and then no name, crosshair or attack bar floats in it. The own camera keeps the world, because one still walks and fights there.
- Pieces come out of the body: at the moment they part, every piece has exactly the place, turn and size it had in the body. A turn taken from a matrix with a scale in it needs `getUnnormalizedRotation(..).normalize()`; `getNormalizedRotation` makes the piece shrink there. Look at the pictures right before and after `apart`.
- Fire is a volume, never a flat picture: `sukuna_fuel.fsh` says what burns, `sukuna_fire.fsh` walks through it with rays at half size, and `sukuna_flame.fsh` puts whole groups of four rays together, so no grid is left. It covers everything that remains, and what burns gets black, breaks into flakes and disappears.
- The words, the bell and the storm come from recordings of the anime and are not free, see `sounds/sukuna/SOURCES.txt`.
- The arms are the plain square arms of Minecraft. They bend as one piece, and no hand has fingers. That is the wish of the user, for every scene.

### Rasengan and Chidori

`Rasengan` and `Chidori` hold the settings, the clock and the sounds, `…Scene` the plan (times, places, cameras), `…Stage` draws. Both use `RasenganPose`: twelve bones for each body, where an arm is given by its wrist and the side of its elbow.

- `KillFilm` is what a film has to do on the arena, `KillWatch` finds the deaths. Only one of all seven kill effects is on at a time, by the wish of the user (`KillDuel.only`, and `KillDuel.loaded` for older settings). While one has the camera, no name floats in the picture (`KillDuel.alone`).
- Arms and legs are tubes (`BodyBox.tube`) that `bend.glsl` bends in the vertex shader, so there is no gap in an elbow.
- Out of the own eyes the arms do not hang on the body. `RasenganPose.own` puts a straight arm of the game, without armor, from a shoulder below the corner of the picture to the hand, and `carry` in the scene holds the hand where one sees it. An open end of a sleeve, a bent stump or a slab across the picture is a mistake. Look at all of it: `Run-NovaCheck.ps1 -Scenes raseneyes` and `chieyes`, a picture every 0.18 s.
- The Sharingan is drawn in pixels over the eyes of the skin (`chidori_body.fsh`), seven to a pixel of the skin: a red iris, a black pupil, three commas. No lids and no smooth outlines, by the wish of the user. Hair and helmets leave the eyes free.
- Lightning is made of straight pieces that find a new way 12 to 25 times in a second, with a hard white core. Right before the camera they get thinner, or one of them would fill the picture.
- A cut of the camera is hidden in a white picture or in the two ink drawings of a blow. "Bright flashes" switches both off.
- The victim is not drawn while the runner comes into the lens (`ChidoriScene.unseen`).
- A sound goes along with what makes it (`ExecutionSounds.move`): the wind with the flying victim, the birds with the hand. A sound that belongs to no place, such as the opening of the eyes, plays in both ears alike (`Kind.near`).
- Most of their recordings are not free, see the `SOURCES.txt` beside them.

### Hollow Purple

`Hollow` holds the settings, the clock and the sounds, `HollowScene` the plan, `HollowStage` draws, with the poses of `RasenganPose`. It follows a video of the film picture by picture, by the wish of the user: before you change it, put the same moment of both side by side.

- The drop (`hollow_drop`) is a scene of its own, about 1.4 times as fast as in the film. It is the same in Cinematic, First person and From behind, and covers the whole picture. The camera goes to the chosen view in the light at its end. In My camera the drop hangs in the world.
- Before the shot there is no ball, only a small star at the end of the raised hand (`HollowScene.ready` follows the arm, so change the pose and not the place). It flares with every ring, once strongly, then it is quiet with a few splinters. The ball grows only after it has left the hand.
- In a film violet smoke hides the world behind the one who holds the star (`smoked` in `hollow.glsl`). It is painted in `hollow_screen.fsh`, so the star and the rings are drawn once more after it (`HollowStage.smoky`).
- The shot belongs to the recording: `WORD` and `BLOW` in `HollowScene` are the times of the word and of the shot in phrase.wav. The recording always plays to its end.
- The ball bends the picture behind it, so it has to be opaque. While it let a little through, the bars of a window were wound up to a sign that nobody wants to see.
- The bite in the body and the blood are made in `hollow_body.fsh`, "Blood" switches the blood off.

## Under a shader pack

A pack has its own sun, shadows and fog. An effect that ignores them looks glued on.

- What lies on blocks or changes their color goes into a second copy of the pack's own program, see `Seasons`. It takes the place from before the pack moves the leaves, so it moves with them. Switched off, the pack runs its first program and nothing costs anything.
- Bodies go to the pack as ordinary geometry, once for the picture and once for the shadows, see `ExecutionStage.give`. Only what the pack cannot know, such as blood, is laid over it, and it multiplies the picture, so light and shadow stay.
- Everything that is drawn over the finished picture (snowflakes, leaves, smoke, haze) takes its light from that picture (`WeatherStage.measure`, `ExecutionStage.measure`), and never from the light map of the game. The numbers stay on the graphics card.
- Look at noon, evening and night with a pack, and at the same leaves in several moments.
