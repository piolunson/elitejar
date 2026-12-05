# εlitεjαr (elitejar) — project notes

Memory file. Update on every decision.
Last updated: 2026-12-04

## Goal

Our own JAR obfuscator, aimed at **Minecraft Fabric mods (1.21.11)**. Purpose: make it
harder for skidders to steal or reupload mod code. Deliberate choice: build it ourselves
instead of using ProGuard/R8.

## Decisions

| # | Decision | Date | Notes |
|---|----------|------|-------|
| D1 | Own obfuscator on **ASM** | 2026-12-03 | |
| D2 | Build: **Gradle (Kotlin DSL)** | 2026-12-03 | shadow jar for distribution |
| D3 | Decisions first, code only after explicit go | 2026-12-03 | |
| D4 | All decisions recorded here | 2026-12-03 | |
| D5 | Target: **Minecraft 1.21.11** → **Java 21** | 2026-12-03 | last obfuscated MC version |
| D6 | **v0.0.0: class rename only** | 2026-12-03 | methods and fields untouched |
| D7 | String encryption later (was 0.0.1, now after mobile) | 2026-12-03 | |
| D8 | No shrinking; add junk code instead | 2026-12-03 | |
| D9 | Input: **single jar** | 2026-12-03 | |
| D10 | **CLI** `-file mod.jar`; double-click opens **GUI**; **mobile** app | 2026-12-03 | one behavior, three entries |
| D11 | **mapping.txt + retrace** | 2026-12-03 | |
| D12 | Brand **εlitεjαr**, technical name `elitejar` | 2026-12-03 | non-ASCII only for branding |
| D13 | GitHub repo with README and releases | 2026-12-03 | done |
| D14 | Loader: **Fabric** | 2026-12-03 | |
| D15 | Mappings: **Mojang official** first, Yarn later | 2026-12-03 | obfuscator itself is mapping-agnostic |
| D16 | **Autodetection + everything configurable** in CLI and GUI | 2026-12-03 | |
| D17 | v0.0.0 renames classes only, does **not** rewrite metadata | 2026-12-03 | forces keep strategy |
| D18 | Mobile: **APK** app, not Termux | 2026-12-03 | shared `core` |
| D19 | Desktop GUI: **Swing** | 2026-12-03 | |
| D20 | GitHub token only in project secrets | 2026-12-03 | never in chat, repo or config |
| D21 | Keep strategy (auto-exclusions) accepted for now | 2026-12-03 | revisit with method/field rename |
| D22 | **Everything in English** — code, comments, CLI, GUI, docs | 2026-12-03 | |
| D23 | 0.0.3: renamed classes also **move packages** — path = SHA-256 of their new file names | 2026-12-03 | one new package per original package |
| D24 | Hash is **per original package**, not per class | 2026-12-03 | keeps package-private/protected access working |
| D25 | Old path hashing renamed to **class encryption layer 1** | 2026-12-03 | it hashes the new file names, not the class bytes |
| D26 | **Layer 2**: class name = SHA-256 of the original class file bytes | 2026-12-03 | names carry no hint; references use the hash, package still shared per original package |
| D27 | 0.0.5 is a **UI-only refresh** — core and output stay unchanged | 2026-12-03 | drop zone, mod card, Advanced collapsed, result card, sticky action bar |
| D28 | Android never overwrites: taken names get a numeric prefix | 2026-12-03 | `2name-obf.jar`, `3name-obf.jar`; mapping follows the final jar name |
| D29 | Brand icon: big teal **ε** with `.jar` underneath | 2026-12-03 | adaptive icon + mipmaps, desktop window icon, `icon.png` in the README |
| D30 | 0.0.8 is **string encryption** with three strengths | 2026-12-03 | `StringLayer`: off, light, strong (default), insane — only the key schedule differs |
| D31 | Four **key modes** | 2026-12-03 | `KeyMode`: seed (one key), separate (per group), category (per package), name (from the stage-3 file names) |
| D32 | Decryptors are **shared and copied** | 2026-12-03 | `--string-group n` files per decryptor; every group gets its own copy in its own hashed package under its own 64-hex name |
| D33 | Strings are decrypted by a **static call**, not `<clinit>` | 2026-12-03 | generated class, Base64 payload, no bootstrap; concatenation (`indy`) rewritten to a `StringBuilder` chain so literals are encrypted too |
| D34 | UI is a **four-tab window** | 2026-12-03 | Main / Logs / Themes / Help on desktop and Android; colour and font pickers, help in EN/PL/RU |
| D35 | 0.0.9 is **math encryption** with three strengths | 2026-12-04 | `MathLayer`: off, light (2 operands), strong (3, default), insane (4, nested); every int/long constant becomes an equivalent inlined arithmetic expression, float/double untouched, no helper class |
| D36 | 0.1.0 is **junk code** with three strengths | 2026-12-04 | `JunkLayer`: off, light (1 block), strong (2, default), insane (4); straight-line, stack-balanced dead arithmetic at method entry — no branches, locals or allocations, so frames and behaviour stay valid |
| D37 | Math and junk **skip class files older than version 49** | 2026-12-04 | `ldc` of an `int` is not guaranteed before Java 5; such classes are left untouched and counted as skipped in the log |
| D39 | 0.2.0 is **method renaming** (stage 7) and **field renaming** (stage 8) | 2026-12-04 | `MemberLayer`: off, safe (private only), full (hierarchy-aware); off by default |
| D40 | Member renames are **all-or-nothing per override group** | 2026-12-04 | union-find over the jar hierarchy; a group with a non-renameable member keeps its name |
| D41 | Member names come from **one pool per descriptor** | 2026-12-04 | never reuse an existing name with that descriptor → no new overrides/hiding |
| D42 | Members of classes with **external supertypes** keep non-private names | 2026-12-04 | their declarations cannot be seen; `full` still renames private members there |
| D43 | `--keep-members owner#name` | 2026-12-04 | escape hatch for reflection, serialization and public API; metadata and access widener members are kept automatically |
| D38 | Math encryption gets an optional **PIN mode** | 2026-12-04 | `--math-pin <code>` / PIN card in both GUIs; operands come from `mega(a, b, c)` (a = digits of the number, b = class file length, c = class files in the project) mixed with the code; empty = old seed-only behaviour, same code + jar = same output |
| D44 | 0.3.0 is **enum constant encryption** (stage 9) | 2026-12-04 | `EnumLayer`: off (default), safe (constants of renamed enums only), full (kept enums too); constant fields get opaque names and every jar reference is remapped |
| D46 | Windows gets **`.exe` launchers** next to the jar | 2026-12-05 | Launch4j 3.50 wraps the same fat jar; `elitejar.exe` is a console build (CLI + GUI on double-click), `elitejar-gui.exe` a GUI build without a console window; `tools/build-exe.sh` rebuilds both, so the exe is not committed |
| D47 | 0.3.3 is **Yarn (Tiny v2) mappings** | 2026-12-05 | `--yarn` loads the Yarn `-v2` jar or a bare `mappings.tiny`; a mapped class and its declared members always keep their names (any namespace matches, so official/intermediary/named jars work), the readable `named` names go into `mapping.txt`; no hierarchy is assumed, so renaming behaviour is unchanged |
| D45 | The enum stage **never changes runtime names** | 2026-12-04 | the name strings and generated `values()`/`valueOf()` stay untouched, so `name()`, `ordinal()`, serialization and configs keep working; reflection on a constant field uses `--keep-members` |

## Keep strategy (consequence of D17)

Classes referenced by `fabric.mod.json`, `*.mixins.json` and `*.accesswidener` must keep
their names, otherwise Fabric cannot find entrypoints and mixins. 0.0.0 therefore:

1. reads `fabric.mod.json` → `entrypoints`, `mixins`, `accessWidener`, `jars`,
2. reads `*.mixins.json` → `package` plus `mixins` / `client` / `server`,
3. reads `*.accesswidener` → `accessible/extends/implements class ...`,
4. keeps those classes (and `META-INF/services` implementations), renames the rest,
5. everything overridable with `--keep` / `--rename` globs and `--no-autodetect`.

## Scope of 0.0.0

CLI: `java -jar elitejar.jar -file mod.jar [-o out.jar] [-m mapping.txt] [--keep <glob>]...
[--rename <glob>]... [--no-autodetect] [--seed <n>] [--dry-run] [-v]`

- Deterministic rename (`--seed`), packages preserved, generated names avoid Java keywords.
- External and protected packages never renamed.
- `mapping.txt`: `old.name -> new.name`, sorted, dotted names.
- Done means: a Fabric test mod (entrypoint + mixin) still loads and runs after
  obfuscation, internal classes are renamed and stack traces can be retraced.
- Out of scope for 0.0.0: methods/fields, string encryption, junk code, shrinking, Yarn,
  metadata rewriting (all except metadata rewriting are later milestones).

## Risks

- **R1** — class rename breaks mod metadata: `fabric.mod.json`, `*.mixins.json`,
  `*.accesswidener`, `META-INF/services`, `Class.forName`, class-name-based resources.
- **R2** — Mixin: `@Mixin(X.class)` literals are remapped by ASM, but `targets = "..."`
  strings must stay untouched; the refmap references mod classes and would break on a
  full rename (masked in 0.0.0 by keep rules).
- **R3** — never remap `net.minecraft.*`, `net.fabricmc.*`, `net.minecraftforge.*`,
  `net.neoforged.*` or libraries.
- **R4** — junk code inside a tick loop hurts FPS/TPS; never inside mixin injection points
  (`VerifyError` risk).
- **R5** — 1.21.11 is the last obfuscated MC version; 26.1 is unobfuscated and
  Yarn/Intermediary stop after 1.21.11 → keep the tool mapping-agnostic.
- **R6** — platform rules: Modrinth has no explicit anti-obfuscation clause (rules of
  2026-08-13), but moderators may treat an obfuscated jar as suspicious.
- **R7** — non-ASCII brand name: use `elitejar` for files, repo, artifact and packages.
- **R8** — double-click needs a `.jar` → Java association; on Windows `javaw` avoids a
  console window. GUI is a thin layer over the same core.
- **R9** — Mojang vs Yarn mappings do not affect renaming; they only matter when deciding
  what counts as mod code.
- **R10** — Android: ASM works fine there (class files, not dex). Needs ASM ≥ 9.6 for
  class file 65 (Java 21). File picking through SAF.
- **R11** — never put the GitHub token in the repo or config; secrets only.
- **R13** — method/field renaming cannot see external declarations: reflection by name,
  serialization callbacks and public APIs of other mods must be kept with `--keep-members`.
  Mixins, access wideners and entrypoints are protected automatically.
- **R12** — this VM talks to a **sha256** GitHub mirror while the workspace repo is
  **sha1**, so `git fetch/push` from the workspace fails with "mismatched algorithms".
  Push from a `/tmp` clone instead.

## Architecture

```
elitejar/
├── core/          # ASM engine, passes, mapping.txt, keep detection — plain Java
├── cli/           # picocli, main, -file; produces the fat jar
├── desktop-gui/   # Swing, starts when there are no arguments
└── android/       # APK app on top of core
```

`core` must stay free of Swing/AWT so it can be reused on Android.

## Android

- Module `android/` (AGP 8.7.3, compileSdk 35, minSdk 26) depends on `core` only; it is
  included in the build only when `ANDROID_HOME` / `ANDROID_SDK_ROOT` is set or
  `local.properties` exists, so desktop builds need no SDK.
- `core` is compiled with `--release 8` (class file 52): d8 accepts it, the desktop jar runs
  on Java 8+, and ASM still parses Java 21 input. Sources therefore avoid records, switch
  expressions, pattern matching and Java 9+ APIs; the tests stay on the toolchain JDK.
- UI: Swift-free plain `Activity` built in code — pick jar (SAF), keep/rename lists, seed,
  autodetect and dry-run toggles, log; after a run it saves the jar then the mapping
  through `ACTION_CREATE_DOCUMENT`.
- SDK installed without root in `~/android-sdk` (cmdline-tools, platform 35, build-tools
  35.0.0). Build:
  `ANDROID_HOME=~/android-sdk gradle :android:assembleDebug`.

## Environment (VM)

- No Java or Gradle in the image and **no root/sudo**; toolchain lives in `~/.toolchain`:
  Temurin **21.0.13.1+2** and Gradle **8.10.2**.
- Run: `JAVA_HOME=~/.toolchain/jdk-21* ~/.toolchain/gradle-8.10.2/bin/gradle ...`
- `~` is not checkpointed — rerun `tools/setup-toolchain.sh` after a restore.
- Maven Central and services.gradle.org reachable.

## GitHub

- Repo: **https://github.com/piolunson/elitejar** (public, account `piolunson`).
- Release **v0.0.0** with `elitejar.jar` asset.
- Release **v0.0.1** with `elitejar.jar` + `elitejar-0.0.1.apk`.
- Release **v0.0.2** with `elitejar.jar` + `elitejar-0.0.2.apk` (mobile refresh).
- Release **v0.0.3** with `elitejar.jar` + `elitejar-0.0.3.apk` (hashed package paths).
- Release **v0.0.4** with `elitejar.jar` + `elitejar-0.0.4.apk` (class encryption layers).
- Release **v0.0.5** with `elitejar.jar` + `elitejar-0.0.5.apk` (UI refresh).
- Release **v0.0.6** with `elitejar.jar` + `elitejar-0.0.6.apk` (Android output polish).
- Release **v0.0.7** with `elitejar.jar` + `elitejar-0.0.7.apk` (app icon and logo).
- Release **v0.0.8** with `elitejar.jar` + `elitejar-0.0.8.apk` (string encryption, tabs).
- Release **v0.0.9** with `elitejar.jar` + `elitejar-0.0.9.apk` (math encryption).
- Release **v0.1.0** with `elitejar.jar` + `elitejar-0.1.0.apk` (junk code, old-class guard).
- Rule: **every update gets a new tag and release** with both assets.
- Push procedure: clone into `/tmp` (sha256), copy the workspace tree into it,
  commit, push with `http.extraheader` built from `$GITHUB_TOKEN`.

## Status

- 0.0.0 implemented: core + CLI + desktop GUI, fat jar, wrapper, 3/3 tests green.
- 0.0.1 implemented: Android APK on top of the same core (SAF picker, save jar + mapping),
  everything translated to English.
- 0.0.2 implemented: mobile refresh — dark theme, tappable input card that opens the system
  file browser, `ModProfile` autodetection (Fabric/Quilt/Forge/NeoForge/plain, mod id, name,
  version, class/entrypoint/mixin counts, autodetected keeps), editable output file name and
  output folder picker (jar + mapping written straight into the chosen folder).
  Version is shown from `BuildConfig.VERSION_NAME`.
- Verified: `--help`, headless GUI message with exit code 2, dry run on a real jar
  (10 classes → 10 renames), end-to-end test loading an obfuscated mod, `ModProfile` on a
  plain jar and on a synthetic Fabric jar.
- Not verified: desktop GUI window visuals and the APK on a real device (VM has no display
  and no emulator). APK was only checked to build and to contain the core classes in its dex.
- 0.0.3 implemented: class paths are obfuscated too. Each renamed class gets a short name
  (`Helper` → `bs`), then its original package is replaced by a SHA-256 path (`ab/cd`) computed
  from the new class file names (`bs.java`, ...) of that package. Grouping per original package
  keeps package-private and protected access intact. `--no-hash-packages` restores the old
  behaviour; desktop and mobile have a checkbox for it.
- 0.0.4 implemented: the old path hashing is now **class encryption layer 1** (`--layer 1`),
  and **layer 2** (`--layer 2`) names every renamed class with the full SHA-256 of its original
  class file bytes; every reference, manifest entry and constant-pool entry points at the hash
  name. Layer 2 still groups classes by their original package (hash of the package's class
  hashes), so package-private and protected access stays intact. `--layer off` is the old
  behaviour. Desktop and mobile have a radio group instead of the single checkbox.
- 0.0.5 implemented: UI-only refresh on both platforms. Desktop: drag & drop anywhere, mod
  summary card, class encryption radios with one-line descriptions, Advanced (seed, autodetect,
  dry-run, keep/rename) collapsed, log collapsed, sticky bottom bar with progress, Result card
  with Open folder / Copy mapping path, remembered seed and layer. Android: sticky bottom bar
  with progress and status, the same collapsed Advanced block, two-line layer radios, Result
  card with Share jar / Copy mapping, remembered output folder, file name and layer.
- 0.0.6 implemented: the Android OUTPUT card shows the chosen folder plus its readable tree path
  (e.g. `Download/mods`). Saving never overwrites: when the name is taken the new file becomes
  `2name`, `3name`, ... and the mapping is written next to it with the same prefix. Both files
  are created through the same clash-aware helper.
- 0.0.7 implemented: brand icon and logo — a large teal ε with `.jar` under it on a dark
  rounded plate. Android gets an adaptive launcher icon plus legacy mipmaps for every density,
  the desktop window gets the same image, and `icon.png` is the logo used in the README.
- 0.0.8 implemented: **string encryption** as stage 4. Every string constant in a method body
  becomes a Base64 payload decrypted by a generated helper; three strengths (light / strong /
  insane) change only the key schedule, four key modes (seed / separate / category / name)
  decide where a group key comes from, and `--string-group` decides how many class files share
  a decryptor. Each group gets its own decryptor copy in its own hashed package under its own
  hashed name. Java 9+ `invokedynamic` concatenation is rewritten into a `StringBuilder` chain
  so concatenated literals are encrypted too. `StringEncryptorTest` covers all strengths, all
  key modes, layer 2, decryptor sharing and plaintext absence; a CLI smoke run executed an
  obfuscated `main` and printed the original text. Desktop and Android now have Main / Logs /
  Themes / Help tabs, colour pickers, font pickers and help in English, Polish and Russian.
- Found during 0.0.8: the first `StringBuilder` rewrite kept one extra reference per append,
  which verified fine when the result was returned directly but failed with `VerifyError` when
  the concatenation was a call argument. Fixed by letting `append` consume and return the
  builder; the fixture now includes a `println("log-" + who)` case.
- 0.0.9 implemented: **math encryption** as stage 5. Every int and long constant pushed in a
  method body is replaced with an equivalent arithmetic expression: light `(a ^ b)`, strong
  `(a * b) + c`, insane `((a * b) + c) ^ d`, with random operands from the run seed. The
  expression is inlined where the constant was, so there is no helper class to delete, and
  32/64-bit wraparound keeps the value identical. `float`/`double` constants, annotation
  values, constant fields, switch keys and `iinc` increments are left alone. The pass runs
  after string encryption, so it also rewrites the constants inside generated decryptors.
  `MathEncryptorTest` covers every strength with small/negative/min/max ints and longs,
  loops, branches, try/catch frames, switches, array sizes, layer 2 with strings, and seed
  reproducibility. Desktop and Android have a "5 · Math encryption" card with the same four
  options and remember the choice.
- Math encryption now **skips class files older than version 49** (`MathEncryptor.MIN_VERSION`):
  before Java 5 an `ldc` of an `int` is not guaranteed, so such classes are left untouched and
  reported as skipped instead of risking a `VerifyError`.
- 0.1.0 implemented: **junk code** as stage 6. Every method gets straight-line dead arithmetic
  at its start: light 1 block, strong 2 (default), insane 4. A block computes random int or long
  values and pops them — no branches, no new locals, no allocations — so existing stack map
  frames stay valid without `COMPUTE_FRAMES` and behaviour is unchanged; a JIT removes the dead
  work. Junk also runs over generated string decryptors, which hides their key constants.
  `JunkEncryptorTest` checks every strength (constructors, instance state, loops, try/catch,
  switches, concatenation, long math), an exact pop count per block, `off` adding nothing,
  old-class skipping and the full layer-2 + strings + math combination.
- 0.1.1 implemented: **math PIN mode**. With a PIN the operands of every rewritten constant
  come from a sin/cos hash (`MathPin.mega`) over the number of digits, the class file length
  and the class count, mixed with the code and the method seed. Without a PIN the old
  seed-only path is byte-for-byte unchanged. On/off lives in CLI (`--math-pin`), the desktop
  math card and the Android math card, and the code is remembered between starts. Tests cover
  the formula range and stability, byte-identical output for one PIN, different output for a
  different PIN, and values still loading.
- 0.2.0 implemented: **method renaming (stage 7)** and **field renaming (stage 8)**. `MemberIndex`
  reads access flags, supertypes, members and annotations; `MemberRenamer` renames a method only
  when its whole override group is inside the jar (union-find over the hierarchy) and it cannot
  be called by name from outside (private, or the class has no external supertype and is itself
  renamed). Constructors, Object/serialization/enum methods, bridges, natives, abstracts,
  `@Override`, mixin members, Kotlin metadata classes, access widener members and
  `--keep-members` globs are protected. Fields follow the same gates without the override group.
  New names come from one pool per descriptor and never reuse an existing name with that
  descriptor, so a rename cannot create an override or hide a member. `mapping.txt` now lists
  `method name+descriptor -> new` and `field name descriptor -> new` under each class. 10 new
  tests (38 total). Next: Yarn (0.2.1).
- 0.3.0 implemented: **enum constant encryption (stage 9)**. `EnumLayer` adds off/safe/full; safe
  renames the `ACC_ENUM` fields of enums whose class is renamed, full also covers a kept enum
  class. The new names come from the run seed and never collide with an existing field name of
  that enum; every `getstatic`/`putstatic` reference, `values()` construction and switch map in
  the jar is remapped through the existing field remapper. Mixin and Kotlin enums, protected
  packages, access widener fields, risky annotations and `--keep-members owner#name` are
  respected. `name()`, `valueOf()`, `ordinal()` and serialization are deliberately untouched,
  so behaviour is preserved; only reflection on a constant field name needs a keep. Mapping
  lines use the normal `field NAME Lowner; -> new` format. 5 new tests (43 total), CLI `--enums`,
  stage 9 cards in the desktop GUI and Android app, trilingual help, docs. Next: Yarn (0.3.1).
- 0.3.1 implemented: **Java 8 runtime target**. `java -jar elitejar.jar` on a Java 8 JVM used to
  die with `UnsupportedClassVersionError` (class file 65), so `core`, `cli` and `desktop-gui`
  now compile with `--release 8`. That required removing every language feature newer than
  Java 8 from those modules: records became plain final classes with the same accessors
  (`MemberRef`, `ObfuscationResult`, `MemberIndex` models, `KeepDetector.Scan`,
  `ModProfile.Profile`, `MemberRenamer` tables, `Obfuscator.ClassEntry`), switch expressions and
  arrow switch statements became classic `switch`, pattern-matching `instanceof` became casts,
  and `List.of`/`Set.of`/`Map.of`/`List.copyOf`/`isBlank`/`lines`/`Path.of`/`readAllBytes`
  were replaced with Java 8 equivalents. `android` keeps Java 17 sources; the tests keep
  building at release 17. Next: Yarn (0.3.2).
- 0.3.2 implemented: **desktop GUI fix** reported by the user — the **Obfuscate** button could not
  be clicked after choosing a jar. `setBusy(false)` runs once in the constructor, when `input` is
  still `null`, so `runButton.setEnabled(!busy && input != null)` left the button disabled; nothing
  enabled it again after `loadInput`, so only a completed run (which could not start) would have.
  `loadInput` now calls `setBusy(false)` and sets the status bar to `Ready - press Obfuscate`.
  Version 0.3.2 everywhere, Android versionCode 15. Next: Yarn (0.3.3).
- 0.3.3 implemented: **Yarn (Tiny v2) mappings**. New `TinyMappings` reader (`.tiny` file or any
  jar with `mappings/mappings.tiny`; all namespaces kept, `named` used for display). `--yarn` in
  the CLI, a Yarn file row with **Browse** under Advanced in the desktop GUI (path remembered in
  preferences), and a **Pick Yarn mappings** button in the Android app (file copied into the
  cache, summary logged). A class or member the mappings declare is never renamed — even when a
  shaded copy sits outside `net/minecraft/` or a `--rename` glob matches it — and `mapping.txt`
  gets a `# elitejar mapping` header, the mappings source and the readable names. Tiny v1 and
  non-Tiny files stop the run with a clear error. 6 new tests (49 total). Version 0.3.3, Android
  versionCode 16. Next: retrace CLI.
- 0.3.1+exe: **Windows launchers**. `tools/build-exe.sh` builds `dist/elitejar.exe` (console:
  CLI output visible in `cmd`, GUI on double-click) and `dist/elitejar-gui.exe` (GUI subsystem,
  no console window) from `cli/build/libs/elitejar.jar` with Launch4j 3.50, wrapping the jar
  inside the exe. Icon `tools/windows/elitejar.ico` (16-256 px) generated from `icon.png`,
  version resource 0.3.1, minimum JRE 1.8. Both exes added to the v0.3.1 release.

## Log

- 2026-12-03 — project start, D1–D4.
- 2026-12-03 — answers on MC version, scope, junk code, UI, metadata → D5–D13.
- 2026-12-03 — Fabric, Mojang first, autodetect + config, APK → D14–D19.
- 2026-12-03 — token in secrets, keep strategy, Swing → D20–D21.
- 2026-12-03 — toolchain installed (JDK 21.0.13.1, Gradle 8.10.2).
- 2026-12-03 — 0.0.0 implemented and tested.
- 2026-12-03 — pushed to GitHub, tag and release v0.0.0.
- 2026-12-03 — everything translated to English (D22); mobile support next.
- 2026-12-03 — Android module added, SDK installed, APK builds and dex contains core; desktop
  tests still green after `--release 17`. Next: string encryption.
- 2026-12-03 — 0.0.2: mobile UI rebuilt (dark theme, input picker card, autodetection summary,
  output file name + folder), `ModProfile` added to core, versions bumped, tag + release v0.0.2.
  String encryption moved to 0.0.3.
- 2026-12-03 — 0.0.3: package paths obfuscated (SHA-256 per original package), `HashPath`,
  option + checkboxes, tests for path derivation and package-private access, tag + release
  v0.0.3. String encryption moved to 0.0.4.
- 2026-12-03 — 0.0.4: layer 1 renamed, layer 2 added (`ClassLayer`, content SHA-256 names,
  `--layer`, radio groups in both GUIs), tests for content hashing and linking, tag + release
  v0.0.4. String encryption moved to 0.0.5.
- 2026-12-03 — 0.0.5: UI refresh on desktop and Android (drag & drop, mod summary card,
  collapsed Advanced and log, sticky action bar with progress, Result card with actions,
  remembered settings), tag + release v0.0.5. String encryption moved to 0.0.6.
- 2026-12-03 — 0.0.6: Android output shows the full folder path and numbers taken file names
  (`2mod-obf.jar`, ...), mapping follows the final name; tag + release v0.0.6. String
  encryption moved to 0.0.7.
- 2026-12-03 — 0.0.7: app icon and logo (ε + `.jar`) generated as PNGs, adaptive icon and
  mipmaps in the APK, window icon in the desktop jar, README logo; tag + release v0.0.7.
  String encryption moved to 0.0.8.
- 2026-12-03 — 0.0.8: string encryption (layers, key modes, shared decryptors, indy concat),
  four-tab UI with themes and trilingual help on desktop and Android, docs updated, tag +
  release v0.0.8. Next: junk code (0.0.9).
- 2026-12-04 — 0.0.9: math encryption (three strengths, inlined int/long expressions, no
  helper class), math card in both GUIs, help in three languages, docs updated, tag +
  release v0.0.9. Junk code moved to 0.1.0, Yarn to 0.1.1.
- 2026-12-04 — 0.1.0: math encryption guarded against class files older than version 49
  (skipped + reported, with tests for 48/49 and a full-pipeline load), junk code stage added
  (three strengths, dead stack-balanced arithmetic, no frames involved), junk card in both
  GUIs, trilingual help, docs, tag + release v0.1.0.
- 2026-12-04 — 0.1.1: math PIN mode (optional code; operands from a sin/cos hash over the PIN,
  number size, class file length and class count), on/off in CLI, desktop GUI and Android,
  trilingual help, tests for reproducibility and code sensitivity, tag + release v0.1.1.
  Yarn moved to 0.1.2.
- 2026-12-04 — 0.2.0: method renaming (stage 7) and field renaming (stage 8), off/safe/full in
  CLI, desktop GUI and Android, member lines in mapping.txt, `--keep-members`, trilingual help,
  10 new tests (38 total), tag + release v0.2.0. Yarn moved to 0.2.1.
- 2026-12-04 — 0.3.0: enum constant encryption (stage 9), off/safe/full, opaque constant
  fields with all references remapped, runtime `name()`/`valueOf()`/`ordinal()` preserved,
  `--enums` in CLI, stage 9 cards on desktop and Android, 5 new tests (43 total), trilingual
  help, tag + release v0.3.0. Yarn moved to 0.3.1.
- 2026-12-05 — 0.3.1: the shipped jar failed on Java 8 with `UnsupportedClassVersionError`
  (class file 65 vs 52), reported by the user on Windows. Core, CLI and desktop GUI now
  target Java 8: records, switch expressions, pattern matching and Java 9+ APIs replaced with
  Java 8 equivalents across those modules. Tag + release v0.3.1. Yarn moved to 0.3.2.
- 2026-12-05 — 0.3.1 (release update): the release had no Windows executable. `tools/build-exe.sh`
  now produces two Launch4j launchers from the fat jar — `elitejar.exe` (console subsystem: the
  CLI prints in `cmd`, no arguments opens the GUI) and `elitejar-gui.exe` (GUI subsystem, no
  console window) — with the jar wrapped inside, icon `tools/windows/elitejar.ico`, version
  resource 0.3.1 and `minVersion` 1.8.0. Verified on Linux: valid PE32, subsystem 3 / 2, and the
  embedded jar is byte-identical to `elitejar.jar` (693 entries, `Main-Class` intact). Not run on
  Windows. Both exes uploaded to the v0.3.1 release.
- 2026-12-05 — 0.3.2: desktop GUI bug reported by the user ("nie moge kliknac obfuscate"). The
  **Obfuscate** button stayed disabled after a jar was chosen: the constructor's single
  `setBusy(false)` ran while `input` was still `null`, so `runButton.setEnabled(!busy && input != null)`
  switched it off, and nothing re-enabled it in `loadInput`. `loadInput` now calls `setBusy(false)`
  and sets the status bar to `Ready - press Obfuscate`. 43/43 tests pass, jar and both exes built
  from the fixed sources, APK versionCode 15, tag + release v0.3.2. Yarn moved to 0.3.3.
