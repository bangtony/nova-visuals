# Nova Visuals

Read only what the task needs:
- [ARCHITECTURE.md](ARCHITECTURE.md) — feature checklist, page capacity, exact helper signatures, constants, hot-update seam, and gotchas.
- [STYLE.md](STYLE.md) — mandatory before drawing any UI, icon, notification, card, panel, or HUD widget.
- [SCENES.md](SCENES.md) — mandatory for Studio, Friends, Title screen, Shader Editor, Atmosphere, Execution, block scenes, and shader packs.
- [BENCHMARK.md](BENCHMARK.md) — mandatory before running tests, screenshots, FPS benchmarks, or hot-update checks.

## Local CLI Tools (`bin/`)

Prefer local tools over reading whole files or verbose command output (run `powershell -File tools/update-bin.ps1` if `bin/*.exe` are missing or outdated):

```powershell
.\bin\rg.exe -n "<text>" src/main/java/nova/visuals
.\bin\ast-grep.exe run --lang java --pattern '<pattern>' src/main/java/nova/visuals
.\bin\rtk.exe git status --short
.\bin\rtk.exe git diff --stat
```

## Engineering Rules

- **Verify the minimum needed.** Build once (`build.ps1`), run one targeted check for the changed feature only. Never launch Minecraft repeatedly to explore UI, never run unrelated suites, and never loop on `Run-NovaUpdate.ps1`. Details and copy-paste DSL live in [BENCHMARK.md](BENCHMARK.md).
- **Report facts.** Include exact numbers (before/after in `ms` when measured) and state honestly what was **not** run. Never replace the user's running game JAR without asking.
- **Keep visual quality.** Never lower quality, counts, distances, or smoothness for FPS numbers — ask the user first.

## Hard Boundaries (Never Break)

1. Do **not** touch `nova.boot`, `nova.visuals.mixin`, `nova_visuals.mixins.json`, or `Live.java` (even comments). They define the hot-update mark `D17D5D4859ED4343`; changing them forces every player to restart. Ignore no `build.ps1` warning — undo or ask the user first.
2. Do **not** remove or alter methods of `Hooks` or their implementations in `Core`.
3. Do **not** add libraries, entry points, access wideners, packages outside `nova.visuals`, or resources read by Minecraft itself (load own files via `getResourceAsStream`). Exception: Iris/Sodium stay in `META-INF/jars`, gated by `Guests`, named only in `IrisBridge`, `IrisPatches`, and `SodiumPatches`.
4. Do **not** touch GL, textures, or game state in `prepare` or static initializers.

## Hot Updates (Press **U**, No Restart)

- Put replaceable code in `nova.visuals` and assets in `assets/nova_visuals`.
- Exchange lifecycle: `prepare` (background) → `arrive` → old `leave` → `settle`. `Core.start` does **not** run on update — initialize there too.
- Prefer existing `Hooks` methods; otherwise add a `@Patch` in `Patches.java` (feature toggle on line 1) or extend `Weaver`. Use `MethodHandle`/`VarHandle` via `MethodHandles.privateLookupIn` for private game members.
- Release external resources (textures, buffers, hooks, files, threads, game option/key changes) in `Core.leave`.
- Register every new `RenderPipeline` in `Core.pipelines`.
- Give new settings defaults and preserve old key names/meanings.
- Check hot update with `Run-NovaUpdate.ps1 -Jar <published.jar>` **once** at the end (only pre-release or when changing `Patches.java`, `Weaver`, `Core.leave`, or `Core.pipelines`).

## Performance & Threading

- **Limits**: ≤ `0.1 ms` `cpu50` and ≤ `0.1 ms` `gpu` per feature; disabled = `0` (switch check on line 1, hold no buffers/textures); no >`3 ms` frame hitch on open/enable/close.
- **Threads**: run heavy work, Java2D, I/O, image decoding, and mesh building on `Workers` (`POOL`, `ART`, `PAGES`, `FILES`). Never create custom pools, never call `get()`/`join()`/`sleep()` on unfinished work in a frame, and never touch GL/`RenderSystem`/`TextureManager` off the main thread.
- **World reads**: snapshot inputs into an immutable `record`; read mobs/players on the main thread; stamp chunk reads with `TerrainChanges`, catch `RuntimeException`, retry with a cap, discard stale results, rebuild only dirty sections nearest-first.
- **GPU & memory**: compute motion/particles in shaders, batch draws (`multiDrawIndexed`), draw full-screen effects after opaque terrain with depth test, blur once via `TrackerGlass`. Depth is reversed (check `getDeviceInfo()`). Chunk large uploads (`4 MB` active / `0.5 MB` prefetch) and partial updates (`PixelPatch`). Free images off-thread and GPU objects one per frame on main. Use `System.nanoTime()`, keep caches (`60 s` map / `12 s` previews), avoid per-frame allocations/streams/strings, and never mutate objects passed to GUI state.
- **Menu & HUD**: paint Java2D via `MenuTextures.Canvas`/`Sheet` (keyed cache) or `PaintTape.record`; keep still pages in `SettledPage`; run live previews only while open; use `HudItems` for item models; persist settings via `SettingsFile` (never write disk in click/slider handlers).

## Git & Releases

- Run `git fetch` before every commit, push, or release; merge upstream commits first. Never rewrite history or force-push.
- Commit, push, and publish only when asked.
- Check existing releases before bumping `version` in `src/main/resources/fabric.mod.json`; never overwrite a published version. Tag `vX.Y.Z`, asset `nova-visuals-X.Y.Z.jar`, create draft → upload all files → publish. Start release notes with `- `.
