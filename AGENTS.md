# Nova Visuals

## Checking changes

Check only the current implementation. For every change, run targeted tests that cover exactly its behavior. If Minecraft is needed, open only the screens required for that check.

Do not run tests for previously implemented features, or the full test suite, unless the user asks for it separately. If an existing scenario covers unrelated features, prepare a short separate one. A regular build packages the mod without full testing.

## FPS: mandatory for every change

A new feature must not noticeably lower FPS, neither in the game nor in the menu. Think about this from the start, not after a complaint. A feature that does not fit the limit below is not finished.

Optimization must not take anything away. Looks, features, smoothness, quality, particle counts and distances stay the same. If something cannot be made faster without a loss, ask the user first.

### Limit

- Reference as of 2026-12-22 (RTX 5060, Ryzen 7 5700X, 1920x1080, render distance 32): about 554 FPS without the mod's features, about 485 with the user's set. The whole set therefore costs roughly 0.26 ms per frame. Before optimization it was 1.2 ms.
- One new feature: at most 0.1 ms per frame for both the processor (`cpu50`) and the graphics card (`gpu`). If it costs more, optimize it. If it still costs more after that, show the user the numbers and ask whether to keep it.
- A disabled feature costs nothing: check the switch on the first line, before any calculations, and do not hold its textures and buffers.
- Opening, first enabling and closing must not cause a hitch. A frame longer than 3 ms caused by the mod's code must be explained and removed.
- Count in milliseconds, not in FPS: 0.1 ms looks completely different at 1000 FPS and at 200 FPS.
- Known leftover, not caused by new changes: the first opening of the Hands panel still gives a frame of about 19 ms in `KnifeGallery.render`.

### What to do: main thread

The main thread draws the frame, so any extra work in it immediately eats FPS. Only draw commands, copying of finished data to the graphics card, and reading the state of the game, mobs and players stay there.

- Run heavy work on the threads from `Workers`: `POOL` for calculations and reading the world, `ART` for live menu and HUD elements, `PAGES` for large pages, `FILES` for writing to disk. Do not create your own threads and pools.
- Do not wait for the result. Check `isDone()`, and until it is ready, show the previous one. Waiting through `get()` is allowed only when the work is already finished or the window was resized under an open menu.
- Before starting the work, collect everything it needs (settings, colors, position) into an immutable `record`. A background thread does not read live settings.
- One thread owns an array or buffer at any moment. Hand over finished data through a queue or an immutable object.
- Limit the number of simultaneous jobs and the number of finished results accepted per frame. The map, for example, accepts at most 10 sections.
- Prepare whatever the first opening needs (fonts, images, glyphs) in the background in advance, like `MenuTextures.warmUp` and `MapLabels.warmUp`.

### What to do: reading the world in the background

- A background thread may only read blocks, heights and light. Read mobs and players on the main thread.
- Take the change number from `TerrainChanges` before reading the blocks. Then a change during the read triggers a rebuild.
- A chunk may be replaced during the read. Catch `RuntimeException`, try again and limit the number of attempts.
- When the world has changed or a section is no longer needed, discard the late result.
- Rebuild only what has changed, starting closest to the player. Do not walk through all chunks or blocks every frame.

### What to do: graphics card

- Compute motion, particle shapes, trails and glow in the shader, passing time and parameters. Do not assemble vertices on the processor every frame.
- Draw identical things in one call. Keep many meshes in one buffer and draw them through `multiDrawIndexed`, like `MapMeshes`.
- Draw a full-screen effect after the opaque terrain with a depth test, so that hidden pixels are not computed. `NebulaSky.drawBehind` works this way.
- Draw the heavy part that does not depend on the camera into a separate texture, and update it only when the change is already visible. The aurora field works this way.
- Leave the shader as early as possible: drop an empty pixel through `discard`, and do not compute expensive noise where its contribution is smaller than one step of 8-bit color. Check that this has not changed the picture.
- Blur once per frame for all widgets through `TrackerGlass`, and only within the cards. Do not add a second blur pass.
- Add every new `RenderPipeline` to `Core.pipelines`, so that it does not compile in the middle of the game.
- Depth is reversed here (closer means larger). Check device capabilities through `getDeviceInfo()` and leave a fallback path.

### What to do: textures, buffers, memory

- Copy large data to the graphics card in parts: up to 4 MB per frame when the user is waiting for it, and up to 0.5 MB in advance. Examples: `KnifeAssets`, `MenuTextures.Sheet`.
- When part of an image has changed, copy only the changed rectangle through `PixelPatch`.
- Free large images on a background thread, and graphics card objects on the main one, one per frame.
- Measure time in seconds through `System.nanoTime()`, not in frames. At 500 FPS, 90 frames pass in 0.2 seconds.
- Do not throw away what will soon be needed again. The map lives 60 seconds without being shown, menu previews live 12 seconds.
- In code that runs every frame, reuse matrices, arrays and buffers. Do not use `stream`, concatenate strings, or create lists and number wrappers there. Garbage causes Java pauses of up to 15 ms.
- Do not change or reuse an object already passed into the GUI state: the game may still be reading it.

### What to do: menu and HUD

- Make Java2D drawings (text, icons, cards) in the background through `MenuTextures.Canvas` or `MenuTextures.Sheet` and keep them in a texture. Redraw only when the key containing everything that affects the pixels has changed.
- If a drawing needs live state, record it through `PaintTape.record` on the main thread and rasterize it in the background.
- Cursor movement, highlighting, switches and sliders do not redraw the page. Only their own small element changes.
- An animation starts when its drawing is ready. Until then the previous page stays, without empty frames.
- Draw a still page in prepared groups through `SettledPage`. Make motion by changing the matrix and opacity, not by drawing anew.
- Live effect previews run only in an open panel.
- Take item models in the HUD through `HudItems`: ordinary ones update once per tick, while the compass, clock, bow and other changing ones update every frame.
- Save settings through `SettingsFile`. Writing to disk from a click or slider handler is not allowed.

### What not to do

- Do not draw Java2D, read or write files, decode images or build meshes on the main thread.
- Do not call `join()`, `get()` or `sleep()` in a frame if the work is not ready yet.
- Do not access `RenderSystem`, OpenGL, `TextureManager` or graphics card buffers from a background thread. Only the main one accepts draw commands.
- Do not create textures, buffers, shaders and fonts every frame.
- Do not upload or free tens of megabytes in one frame. That is how the knife textures caused a 43 ms hitch.
- Do not read pixels back from the graphics card every frame.
- Do not make a separate draw call for every section, particle or character.
- Do not redraw a whole page or a whole atlas for the sake of one element.
- Do not free the map or textures just because a menu was opened.
- Do not go through all blocks, chunks, mobs or slots every frame if nothing has changed.
- Do not update once every few frames to hide the cost: instead of stable FPS it becomes uneven.
- Do not lower quality, size, distance or counts for the sake of numbers.
- Do not consider something faster without a measurement, and do not promise the user zero impact.

### How to measure

Measure only the new feature and what it touches. This is part of the targeted check, not a full test suite.

1. Before the changes, save the working build as `build/smoke/before.jar`. After the changes, build the mod through `build.ps1`.
2. For the game, use `build/smoke/Run-NovaBench.ps1`. Add a scene with only the new feature to `configure` and compare it with `none`. Then compare both builds in the `user` scene: `-Scenes 'none,user' -Seconds 8 -View 32 -Load 30000`.
3. For the menu, use `build/smoke/Run-NovaMenuBench.ps1` and take only the scenes you need: `idle`, `cursor`, `tabs`, `dialogs`, `sliders`, `toggles`, `theme`, `open`. Look not only at FPS but also at `frames>3ms` and `max`.
4. Measure each build in the game twice, in the order old, new, new, old. The error is about 0.07 ms in `cpu50` and `gpu`, and up to 0.1 ms in FPS itself.
5. The `-Profile` parameter shows which of the mod's methods occupy the main thread, and in the menu also what exactly every long frame was doing (`NOVA_SLOW`). Look for the cause there, not at random.
6. Compare looks with screenshots of the same state: `Run-NovaCheck.ps1` for the world, the `shots` scene for the menu, `java build/smoke/NovaShotDiff.java <screenshot folder> <old tag> <new tag> x y w h <tolerance>` for pixels (it skips the lower left corner with the FPS counter). Capture an animation in the same phase, and wait for loading to finish. Otherwise the difference means nothing.
7. Run only one measurement at a time. The user's game must be closed during it. Their profile is read-only.
8. Make sure the scenario really did what it was supposed to: the clicks worked, the panel opened, the effect is visible in the screenshot.

### Updates without a restart

- Every release must turn on without a restart. The mixins, `nova_visuals.mixins.json` and `nova.boot` stay in the game until it closes, so they are frozen: do not add, change or remove anything there. `build.ps1` warns when their mark has changed, and such a release needs a restart.
- When a feature needs a new place in the game, write a static method with `@Patch` in `Patches.java`. It can run at the start or the end of a method, before, after or instead of a call. It is connected at the start of the game and also during an update of a running one. A patch that is no longer in the new version disappears.
- A new version keeps every method of `Hooks`: the frozen mixins still call them.
- A patch checks the switch of its feature on the first line. After adding one, check it with `build/smoke/Run-NovaLive.ps1`. Connecting new patches costs one pause of about 50 to 90 ms per update.
- A new version replaces the old one in a running game. Whatever a class holds outside itself (graphics card objects, shutdown hooks, files, threads) must be released in `Core.leave`.
- Check a change here with `build/smoke/Run-NovaUpdate.ps1`.

### Before finishing

- The feature fits the limit, and when disabled it costs nothing.
- First opening, enabling, changing the world and leaving the game cause no hitch or error.
- The look and behavior of everything else the change touched have not changed.
- The report to the user has numbers before and after, and says honestly what was not checked.
- Replace the mod in the game only at the user's request and only while the game is closed. Replacing the file while the game is running causes crashes. Keep the old build.
