# Architecture Map

Quick orientation for `src/main/java/nova/` (flat `nova.visuals` package, ~180+ classes). Read this instead of scanning the whole tree at the start of a chat.

## Package & Hot-Update Seam

| Location | Loaded | Replaceable on **U**? | Role |
|---|---|---|---|
| `nova.boot.*` | Once at launch | **No** (frozen mark `D17D5D4859ED4343`) | `Boot.mod`, `Hooks` interface, loader |
| `nova.visuals.mixin.*` | Once at launch | **No** (frozen mark) | Thin mixins calling `Boot.mod` |
| `nova.visuals.Core` | Swapped on **U** | Yes | Implements `Hooks`, owns `pipelines()`, `tick()`, `render()`, `leave()` |
| `nova.visuals.Patches` | Re-woven on **U** | Yes | `@Patch` hooks into Minecraft methods (check feature switch on line 1) |
| `nova.visuals.Weaver` | Re-woven on **U** | Yes | Bytecode weaver for `@Patch` (`RETURN`, `REPLACE`, etc.) |
| `nova.visuals.*` | Swapped on **U** | Yes | All features, UI, HUD, shaders |
| `assets/nova_visuals/` | Read via `getResourceAsStream` | Yes | Shaders, `languages.txt`, audio |
| `IrisBridge`, `IrisPatches`, `SodiumPatches` | Moved to `assets/nova_visuals/guests` by `build.ps1` | Startup-only | Only classes allowed to name Iris/Sodium; always gate behind `Guests` |

Lifecycle on update: `prepare` (background, no GL/game writes) → `arrive` → old `leave` (release resources) → `settle`. `Core.start` is **not** called during hot update.

## Add a New Feature in 4 Edits

Use `Panel` (handles window layout, height, search, saving, Reset automatically):

1. Create `src/main/java/nova/visuals/MyFeature.java` extending `Panel`:
   - `super("my_feature", "My Feature", MenuIcon.X, "Card description.", "search keywords")`
   - `widget` resolves automatically via `TrackerDialog.Widget.valueOf(id.toUpperCase(Locale.ROOT))`.
   - Override `tick`, `message` (chat), `attacked`, `damaged`, `render` (HUD), `draw` (world), `preview` (stage), `stageHit`/`stageClick`, `closed`, `switched`, `loaded`/`saved`/`restored`.
2. Add `MY_FEATURE` to `enum Widget` in `TrackerDialog.java`.
3. Add `static final MyFeature MY_FEATURE = new MyFeature();` and place it in the page array in `Panels.java`.
   - If the feature draws world-space `HudTag` labels via `HudSpace`, also add it to `Panels.labels()`.
4. Add 6-language lines (`English|Ukrainian|Russian|Spanish|Portuguese|Polish`) to `src/main/resources/assets/nova_visuals/languages.txt`.
   - Feature names stay English in all languages: prefix the line with `=`.

### Current Page Capacity (5×3 = 15 cards max per page)

| Page (`Menu.*`) | `Panels` array | Used / 15 | Free |
|---|---|---|---|
| `VISUALS` | `WORLD` (`8` manual + `7` panels) | `15 / 15` | `0` (full) |
| `HUD` | `HUD` (`9` manual + `6` panels) | `15 / 15` | `0` (full) |
| `PLAYERS` | `PLAYERS` (`1` manual + `1` panels) | `2 / 15` | `13` |
| `FIRST_PERSON` | `FIRST` (`5` manual + `8` panels) | `13 / 15` | `2` |
| `COMBAT` | `COMBAT` (`5` manual + `3` panels) | `8 / 15` | `7` |
| `HELPER` | `HELPER` (`0` manual + `15` panels) | `15 / 15` | `0` (full) |
| `AUCTION` | `TRADE` (`0` manual + `4` panels) | `4 / 15` | `11` |

*(Check `Menu.java` / `Panels.java` if this table looks outdated after adding cards.)*

## Shared Helpers & Exact Signatures

| Class / API | Purpose / Exact Trap-Free Signature |
|---|---|
| `Panel.Options` | `new Options(key, names(...), icons(...), boolean... initial)` (up to 4 in a row) |
| `Panel.Marks` | Rows of 4 tri-state toggles (`NEEDED=1`, `UNWANTED=2`) |
| `Panel.Choice` | Segmented selector; >5 items wrap cleanly onto 2 rows |
| `Panel.Slider` | `new Slider(key, label, unit, min, max, initial, step)` (or `Helper.time(...)` for seconds) |
| `Panel.Tint` | Accent / custom color control |
| `Panel.Key` | `new Key(key, label, initialCode)` |
| `Panel.Text` | `new Text(key, label, icon, initial, hint, max)` (or with trailing `Key hot`) |
| `Panel.Action` | `new Action(String label, MenuIcon icon, MenuIcon buttonIcon, Supplier<String> button, Runnable run)` (`run == null` opens layout editor) |
| `Panel.only(cond, part)` | Dims & disables a part when `cond` is false |
| `Panel.stageHit(x, y)` / `stageClick(at)` | Optional interactive regions inside the stage (IDs `0..63`, mapped to `STAGE_FIRST + at`) |
| `Helper` | `player(mc)`, `send("/cmd")`, `tell(title, words)`, `time(sec)`, `Pause` cooldown helper |
| `HudText` + `Quads` | **Textured single-call HUD/stage renderer** (Latin + Cyrillic + `× → · … —`). **`Quads` has no `rect`/`border`** — draw rounded pills/cards with `HudText.bar(pen, x0, x1, cy, thick, color)` in the same batch! |
| `RowList(least, limit)` + `Panel.view()` / `picked(row, tool)` | A list with tools inside of a `Panel` window (waypoints, accounts, events) |
| `Panel.Commands(x, wide, cy, runs…)`, `Panel.width()` / `least()` / `beside(m)`, `RowList.BUTTON` | A wider window: the list and the parts stay in the usual column on the left, `beside` paints the right. Tiles that act on the chosen row and say what they would do now (`Face.main/of/over`), and the button inside of a row. `Text(key, icon, hint, max, face, run)` is a field with its own button |
| `HudSettings.visuals()` / `applyVisuals(p)`, `ConfigBook`, `ConfigPreview` | The part of the settings that a config carries (a new `Section` or `Panel` joins by itself, private keys go into `PRIVATE`), applied completely or not at all; the library and the check of foreign values; the widgets of a config. `ConfigScene` gives its time, rain, fog and nebula to the valley (`MiniWorld.Scene.CONFIG`, `FogStage.hold`), which is drawn below a hole in the window, 4 times larger than the screen and halved twice |
| `ServerPolicy.refuses(widget)` / `sees(player, entity)` | A click on something the server does not allow, with a notice / whether the player really sees an entity (remembered for a moment) |
| `Sketch.tilt(degrees)` | Leans everything drawn after it, for the motions of icons |
| `HudSpace` + `HudTag` | World-to-screen projection (`HudSpace.begin(w,h)`, `at(x,y,z,edge,spot)`) + glass world/crosshair tag cards |
| `NotificationsHud` | `module(name, on)`, `info(title, sub)`, `done(icon, title, sub, value, calm)` (updates existing card instead of stacking duplicates) |
| `TrackerGlass` / `GlassAbove` | Shared frosted-glass blur (single pass per frame) |
| `Workers` | `ART` (1), `PAGES` (1), `FILES` (1), `NET` (1), `MEDIA` (1), `MAKERS`, `CODE` (4), `POOL` (`1..6`) |
| `SettingsFile` | Async config persistence (never write disk inside click/slider handlers) |
| `MenuTextures.Canvas` / `Sheet`, `PaintTape`, `SettledPage` | Background Java2D rasterization & cached page groups |

## Key Constants & UI ID Ranges

- Dialog width: `TrackerDialog.W = 760`, header: `HEADER = 92`, content: `x = 32..728` (`696` wide).
- Preview stage in `Panel.preview(g, opacity, style)`: `x = 32..728`, `y = Menu.STAGE_Y (112) .. Menu.STAGE_Y + MiniWorld.H (312)`, `MiniWorld.W = 696`, `MiniWorld.H = 200`.
- Pages of the Studio: `Menu.STUDIO` (also the kill effects and the emotes), `Menu.TOTEMS = 15`, and the four cards before them, `Menu.HUB = 16`. The scenes of `HUB` and `TOTEMS` share `HallStage`; release a new stage in `Core.leave` and `Core.guiReload`
- Menu canvas: `Menu.WIDTH = 2150`, `Menu.HEIGHT = 1400`. The sidebar ends at `Menu.SIDE = 434`, a page is `Menu.PAGE_W` wide and its content begins at `Menu.LEFT`. Derive every width from them, also in pictures, shaders and `blit` calls. Never write the number.
- Control ID ranges: `TrailPanel.RESET = 2033`, `Panel.STAGE_FIRST = 19936` (`..19999`), `Panel.FIRST = 20000`, `CrosshairPad.ID = 90000`.

## Project Gotchas

- **`Minecraft.user` is `private final`** (Java 25) — never mutate it with `Unsafe`; substitute via `@Patch(in="net.minecraft.client.Minecraft", method="getUser", at=Patch.At.RETURN)` (see `AccountSwitcher`).
- **Build & smoke paths**: `build.ps1` and `build/smoke/*.ps1` default to `%APPDATA%\NOVA Utilities\minecraft` and `%USERPROFILE%\.cache\codex-runtimes`. Pass `-Minecraft "$env:APPDATA\.minecraft"` / `-Jdk $env:JAVA_HOME` when those differ.
- **Hidden profiler output**: `Run-NovaMenuBench.ps1` and `Run-NovaBench.ps1` wrappers print only `NOVA_SMOKE`. Read `NOVA_SLOW` / `NOVA_PROF` directly from `build/smoke/arena-fabric/stdout.log`.
- **Multiple contributors push to `main`**: always `git fetch` before commit/push/release; keep history, never force-push.
- **Ignore untracked local artifacts** when staging (e.g. `Recording (*.mp3)`, `tools/release/`) — stage `src/` or explicit files, never blind `git add .`.
- **Item in the hand**: after a hit that misses, Minecraft resets the swap timer and lowers the item. A swing of `Hands3d` that has to stay in view takes this back (`missed`/`raised`), the real change of an item keeps its motion. The keyframes of the Combo are in `ComboSwing`.
- **Maximized window**: the game maximizes its window at the start. Every test script passes `-Dnova.window=keep`, so that pictures and FPS have a fixed size; a new script has to do the same.
- **The game itself with less work** (`Lean`): same picture, fewer calls to the driver. Merged entity draws, direct clears, item sides that look away are skipped, and the places of all Sodium regions go to the card in one upload per frame (many small uploads between draws stall OpenGL on NVIDIA, that cost 8 %). It stands aside while Iris runs a shader pack. `Lean.allowed=false` is the way of the game, `Lean.parts` switches single parts.
- **`LeanVulkan`**: the same for `VulkanCommandEncoder`. Passes on the same target stay one pass. Everything else that uses the command buffer must call `flush` first.
- **`ShaderStore`**: compiled shaders in `config/nova-visuals-shaders.bin`, keyed by the whole source. Any problem falls back to the compiler of the game.
- **Map tiles**: quads are grouped by side (`MapMesher.GROUPS`), and only the two sides that face the eye are drawn.
- **Zero-cost disabled check**: every `Patches.*` hook and `Panels.*` callback checks `enabled` on line 1.
