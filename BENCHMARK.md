# Testing & Benchmarking

Verify **only** the feature you changed. One build, one targeted launch, zero exploratory restarts.

## Verification Ladder

Stop at the lowest tier that proves your change:

| Change | What to run | Runs |
|---|---|---|
| Code/logic refactor, no visual change | `build.ps1` (+ relevant `tools/*Test.java` if one exists) | 0 game launches |
| Menu / UI / panel change | `build.ps1` → **1** `Run-NovaMenuBench.ps1` scene (dark + light + shots in one launch) | 1 launch |
| World effect / rendering change | `build.ps1` → **1** `Run-NovaCheck.ps1` or `Run-NovaBench.ps1` run | 1 launch |
| Performance optimization | Save `build/smoke/before.jar` before editing → `Run-NovaBench.ps1` in `old, new, new, old` order | 4 runs total |
| Touched `Patches.java`, `Weaver`, `Core.leave`, `Core.pipelines`, or pre-release | `Run-NovaUpdate.ps1 -Jar <published.jar>` | **1 run max** at the end |

Rules that save time and limits:
- **Never** launch Minecraft once to inspect coordinates, again for screenshots, and again for timing. Read static constants via `value()`/`menuInt()` and combine actions + both themes + `snap()` in **one** scene.
- **Never** run `Run-NovaUpdate.ps1` repeatedly while iterating. Verify the build mark (`hooks=D17D5D4859ED4343`) from `build.ps1` (instant, free), and run `Run-NovaUpdate.ps1` **once** after the feature is done.
- **Never** run the full suite or unrelated scenes unless explicitly asked.
- **Never** run two measurements in parallel or while the user's game is open (user profile is read-only).

## Script Map

All tracked harnesses live in `build/smoke/`:

| Script / Tool | Purpose | Key flags |
|---|---|---|
| `build.ps1` | Compile & package JAR; prints warning if hot-update mark changed | `-Minecraft <dir>`, `-Jdk <dir>`, `-Check None\|NavigationMask\|NavigationMotion\|Full` |
| `build/smoke/Run-NovaMenuBench.ps1` | Menu FPS, `frames>3ms`, `max`, UI screenshots, theme switches | `-Scenes <csv>`, `-Tag <name>`, `-Jar <jar>`, `-Light`, `-Profile`, `-Seconds <n>`, `-Jdk <dir>`, `-Width 1920`, `-Height 1009`, `-GuiScale 2` |
| `build/smoke/Run-NovaBench.ps1` | World `FPS`, `cpu50`, `cpu99`, `gpu` ms | `-Scenes <csv>`, `-Seconds 8`, `-View 32`, `-Load 30000`, `-Freeze`, `-Profile`, `-Jar <jar>`, `-Tag <name>`, `-Jdk <dir>` |
| `build/smoke/Run-NovaCheck.ps1` | World screenshots (`map,churn,fog,pulse,card,outline`) | `-Scenes <csv>`, `-Tag <name>`, `-Jar <jar>`, `-Light`, `-Profile` |
| `build/smoke/Run-NovaStart.ps1` | Start of the game: maximized window, loading screen in small steps, title screen, one more reload | `-Tag <name>`, `-Accent '#C989FA'`, `-Light`, `-Measure` (no pictures: `NOVA_GAP` = every pause over 25 ms and its code), `-Jar <jar>` |
| `build/smoke/Run-NovaStart.ps1 -World` | Three joins: time from the click to the world | `-New` (new worlds), `-Look 4` (seconds in the menu before the click), `-Quick` (only times), `-Chunks 12` (with `-Quick`: when all chunks are there and drawn), `-Measure` (`NOVA_JOIN` stacks, `NOVA_PIPELINE` compiled after the click, `NOVA_PAUSE` in the menu, loaded classes for `join.txt` in `pauses.log`), `-Changes` (the player changes their mind) |
| `build/smoke/Run-NovaUpdate.ps1` | In-game hot update via **U** against local server (`tools/update_server.py`) | `-Jar <published.jar>`, `-New <build.jar>`, `-Port 8791` — must print `NOVA_SMOKE PASS` |
| `build/smoke/NovaShotDiff.java` | Pixel diff (skips bottom-left FPS counter) | `java build/smoke/NovaShotDiff.java <dir> <oldTag> <newTag> x y w h <tolerance>` |

> Note: `build/smoke/*.ps1` defaults `$base` to `%APPDATA%\NOVA Utilities\minecraft` and falls back to `%USERPROFILE%\.cache\codex-runtimes\...` for `-Jdk`. Pass `-Jdk $env:JAVA_HOME` (and `-Minecraft "$env:APPDATA\.minecraft"` for `build.ps1`) if those defaults differ on your machine. If the script cannot run here, state that honestly in your report.

## Menu Test DSL (`Run-NovaMenuBench.ps1`)

Add a single `case "<name>" -> { ... }` inside `play(String name)` in `build/smoke/Run-NovaMenuBench.ps1`. Do **not** guess pixel coordinates — read them from the live classes.

### Built-in helpers
- **Reflection / state**:
  - `value("Menu", "STUDIO")` — read static field from `nova.visuals.<Class>`
  - `put("Class", "field", val)` — set static field before opening a page/panel
  - `menuInt("rowCount", page)` / `menuInt("actionX", row)` / `menuInt("cellY", row)` / `menuInt("switchX", row)` — compute exact layout coordinates
  - `field("Class", "name")`, `get(obj, "field")`, `call("Class", obj, "method", args...)`
- **Navigation & input** (menu canvas is `2150×1400`):
  - `page(wait, pageConst)` — click sidebar link (`VISUAL`, `HUD`, `COMBAT`, `PLAYERS`, `FIRST`, `STUDIO`, `SETTINGS`, or `((Number)value("Menu","HOME")).intValue()`)
  - `gear(row)` / `toggle(row)` — exact center of card gear button / toggle switch on the current page
  - `tile(wait, idx)` — click Studio dock tile `idx`
  - `click(wait, pt)` — move to `pt` + left click (`down`, 12 ms, `up`)
  - `at(px, py)` — move cursor in `2150×1400` menu coordinates
  - `inDialog(u, v)` — move cursor inside the open `TrackerDialog` (`u, v` in `0..1`)
  - `down()`, `up()`, `drag()`, `press(SDL_SCANCODE_*)`, `esc()`
  - `sweep(seconds, points)` — smooth cursor path across points
- **Timing & capture**:
  - `then(wait, () -> { ... })` — schedule an action after `wait` seconds (relative to previous step)
  - `snap(wait, "label")` — wait, then save `build/smoke/arena-fabric/screenshots/minimap-<Tag>-<label>.png`

### Single-launch recipe (dark + light in one run)
```java
case "myfeature" -> {
    then(0, () -> { put("MyFeature", "enabled", true); });
    page(0, VISUAL);
    double[] theme = {num(value("Menu", "THEME_X")), num(value("Menu", "THEME_Y"))};
    for (var mode : new String[]{"dark", "light"}) {
        click(.8, gear(0));                  // open dialog (use actual card index)
        snap(1.0, mode + "-panel");          // capture settled state
        then(.1, () -> inDialog(.5, .3));    // hover/interact inside dialog
        then(.02, this::down); then(.05, this::up);
        snap(.6, mode + "-active");
        then(.1, this::esc);
        click(.5, theme);                    // flip theme inside the same launch
    }
    then(.4, () -> {});
}
```

### Gotchas (avoid wasted reruns)
1. **Fresh-screenshot assertion**: at exit, `Run-NovaMenuBench.ps1` requires `screenshots/minimap-<Tag>-<scene>.png` to exist for **every** comma-separated name in `-Scenes`. Always match `-Scenes` to the `snap(...)` labels (or capture a final `snap(..., "<scene>")`).
2. **Hidden profiler output**: the wrapper only prints lines matching `NOVA_SMOKE`. With `-Profile`, read `NOVA_SLOW` (menu) and `NOVA_PROF` (world) directly from `build/smoke/arena-fabric/stdout.log` — do **not** re-run the game looking for them:
   ```powershell
   Select-String build/smoke/arena-fabric/stdout.log -Pattern 'NOVA_SLOW|NOVA_PROF|NOVA_SMOKE'
   ```
3. **Animation phase**: wait for loading/settle before `snap()`, and capture animations in the same phase before calling `NovaShotDiff.java`.
4. **Menu-only check**: confirm clicks actually changed state (log before/after with `System.out.println("NOVA_SMOKE ...")`).

## World Bench Scenes (`Run-NovaBench.ps1`)

Pictures of effects in the world: `Run-NovaCheck.ps1 -Scenes effects` (75 s), or only `emotes`, `kills`, `beasts` (Singularity, Rift and Verdict on four mobs) and `tags`. In the Studio: `Run-NovaMenuBench.ps1 -Scenes glassall` and `auraall`. All pages in both themes: `wide`. The search: `find`. Light and shadow of the Studio from far and close: `grain`. The change of the theme in the middle of its circle: `reveal`. All backgrounds of the title screen and the lobby: `backs`. The places of the kill effects: `places`. The theatre: `emotepage`, `emotelook`. Ryoiki Tenkai in the Studio: `domain`, `domainback`, `domainfirst`, `domainfree`, `domainshort` (one view each, `-Moments '9.4,9.52'` takes pictures at these seconds of the scene as `d1940`, `d1952`) and `domainlook` (card, window, light theme). In the world: `Run-NovaCheck.ps1 -Scenes domain -Seconds 40` shows all four views, `domainsound` (42 s, not muted) prints when every sound begins and ends, also in `Run-NovaMenuBench.ps1`, `Run-NovaBench.ps1 -Scenes 'domoff,domidle,domstorm,domfire,domback,domlive' -Seconds 15` measures it.

Rasengan and Chidori have the same scenes with their own names. In the Studio: `rasen`, `rasenback`, `rasenfirst`, `rasenfree`, `rasenshort`, `rasenroom`, `rasendojo`, `rasenlook`, `rasensound`, and `chi`, `chiback`, … `chisound`. In the world (`Run-NovaCheck.ps1`): `rasen`, `rasensound`, `chi`, `chisound` (45 s), and only out of the own eyes `raseneyes`, `chieyes` (24 s). Measured by `Run-NovaBench.ps1`: `rasoff`, `rasidle`, `rassmoke`, `rasball`, `rasdrill`, `rasblast`, `raslive`, and `chioff`, `chiidle`, `chieye`, `chirun`, `chibody`, `chiburst`, `chilive`. Hollow Purple: `hol`, `holback`, `holfirst`, `holfree`, `holshort`, `holroom`, `holdojo` in the Studio, `hol` (45 s, all four views), `holeyes` and `holsound` (48 s) in the world, measured by `holoff`, `holidle`, `holorbs`, `holdrop`, `holwait`, `holfly`, `holwound`, `hollive`. Boss Bars: `bossbars`. View Model: `viewmodel`. The window Configs with all its buttons, without the service: `Run-NovaMenuBench.ps1 -Scenes configs`; its logic and pictures without the game: `tools/ConfigShareTest.java` without arguments.

The first page of the Studio: `hub` (coming, highlight, themes, every card opening `go-K-n` and closing `back-K-n`), `hubglow` (highlight), `hubkills` (the four blows on the card), `hubdance` (every pose of the dance at its time), `hubstage` (measured at rest). Totems: `totempage`, `totemstage0..2`, `totemall` (the rows behind All), `totemturn` (prints the ring and the camera while it turns), `hubwords` (all languages), in the world `Run-NovaCheck.ps1 -Scenes totem -Seconds 18` (hands, slots, ground, frame, saving the player), measured by `totemoff` and `totemon`. Several scenes go into one list. Close other games before measuring, they change the numbers by half.

The game with the settings of the player: `-Mine` copies them, `-Place <world>` with `-Land` flies over a normal world, `-Vulkan` starts on Vulkan (also in `Run-NovaMenuBench.ps1`). Scenes: `mine` (our features on), `mine-*` (only the game and Sodium), `mine-Minimap+Capes` (without these). Suffixes before the minus: `@old` (the own way of the game, see `Lean`), `@p=N` (parts of `Lean`), `@pair` (pictures old, new, new), `@crowd`, `@mobs`, `@chests`, `@turn`, `@still`; any other `@x` only makes the name different. The first scene of a run is always too slow, repeat it. With 1920x1009 and view 12, 0.5.10 to 0.6.1: OpenGL `mine-*` 1036/1107 to 1262/1417, `mine` 828/889 to 1032/1040, `mine@crowd-*` 289 to 428, `mine@crowd` 233 to 320. Vulkan 0.6.1: 1792, 1188, 598. In 640x360 OpenGL is not faster: the driver and the processor are the limit there, and a quarter of the frame is the present itself.

The test game plays no music (`soundCategory_music:0.0` in every script). Keep it so: the user hears it. Only the scenes that check a sound turn the master volume up.

Add a branch inside `configure(Minecraft mc, String scene)`:
- Toggle features via `put("Class", "enabled", true)` or `effect("SKY"|"PARTICLES", true, mode)`.
- Use `panels("panel_id")` (or `panels("*")`) to isolate a `Panel` feature, or mirror the `ATMOSPHERE`/`EXECUTION` reflection blocks for `Panels.*` fields.
- Use `command(mc, ...)` for deterministic world setup (position, time, blocks, mobs).
- Always compare your new scene against `none` (and `user` when checking combined cost):
  ```powershell
  powershell -File build/smoke/Run-NovaBench.ps1 -Scenes 'none,myfeature' -Seconds 8 -View 32 -Load 30000 -Jar build/smoke/before.jar -Tag old
  powershell -File build/smoke/Run-NovaBench.ps1 -Scenes 'none,myfeature' -Seconds 8 -View 32 -Load 30000 -Tag new
  ```

## Performance Budget & Output

- **Baseline** (2026-12-22, RTX 5060, Ryzen 7 5700X, 1920×1080, view 32): ~`554 FPS` bare / ~`485 FPS` user set (~`0.26 ms` total).
- **Per-feature limit**: ≤ `0.1 ms` `cpu50` **and** ≤ `0.1 ms` `gpu`. Disabled = `0`.
- **Hitch limit**: no frame > `3 ms` caused by mod code on open, first enable, or close. (Known baseline exception: first open of Hands panel, ~`19 ms` in `KnifeGallery.render`.)
- **Noise floor**: ~`0.07 ms` in `cpu50`/`gpu`, ~`0.1 ms` in FPS. Report milliseconds, not just FPS.
- **A/B order** (for real perf work): `old, new, new, old` (each measured twice).
- **Outputs**:
  - World: `NOVA_SMOKE <scene> FPS <n> cpu50 <ms> cpu99 <ms> gpu <ms> ms`
  - Menu: `NOVA_SMOKE <scene> FPS <n> p50 <ms> p99 <ms> p99.9 <ms> max <ms> frames>3ms <k> >6ms <m> of <total> gpu <ms>`
  - Menu hitches (`-Profile`, in `stdout.log`): `NOVA_SLOW <scene> <ms> @<t> gc <gcMs>` + top 3 stacks
  - World profiler (`-Profile`, in `stdout.log`): `NOVA_PROF <scene> mod <pct>%` + top 32 methods

## Headless Unit Tests

For pure logic/layout changes, compile and run the targeted file in `tools/` instead of launching Minecraft (e.g. `MenuGridTest.java`, `NavigationMaskTest.java`, `NavigationMotionTest.java`, `ServerTextTest.java`, `KitCollectorTest.java`, `TargetCardTest.java`, etc.). `build.ps1 -Check NavigationMask|NavigationMotion|Full` runs the built-in navigation/UI checks.
