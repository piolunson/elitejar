# εlitεjαr

<img src="icon.png" alt="εlitεjαr icon" width="140">

JAR obfuscator for Minecraft mods (Fabric 1.21.11). Version **0.3.3** — nine obfuscation
stages, a UI built around four tabs, and everything the loader needs left untouched.

The shipped `elitejar.jar` is compiled for **Java 8** (class file version 52), so it runs on
any JRE 8 or newer — including the Java 8 that a default Windows install puts on the PATH.
Each release also ships ready-made Windows launchers, `elitejar.exe` and `elitejar-gui.exe`,
with that same jar wrapped inside the exe.

## What it does

- renames mod classes to short names (`Helper` → `bs`),
- **layer 1** (default, `--layer 1`): moves them out of their original packages — each original
  package becomes a SHA-256 derived path (`com.example.mod` → `ab/cd`), so the old structure is
  gone while package-private access between the classes of one package still works,
- **layer 2** (`--layer 2`): the class name **is** the SHA-256 of that class file's bytes
  (`Helper` → `3f9c…`), so the name no longer carries any hint about the class, and every other
  class references it by that hash. Classes that shared an original package still share one
  hashed package, keeping package-private and protected access working,
- `--layer off` keeps the original packages and only changes the class names,
- **string encryption** (`--strings light|strong|insane`, default `strong`): every string
  constant in a method body is replaced with a Base64 payload that a generated helper decrypts
  at runtime. The three strengths only change the key schedule — light uses one XOR key,
  strong keys the payload with the character index, insane adds a second key stage and a
  reversed payload. Java 9+ compiles concatenation into `invokedynamic`; those sites are
  rewritten into a `StringBuilder` chain, so concatenated literals are encrypted too,
- **key modes** (`--string-key seed|separate|category|name`): one key for the whole jar, one per
  group of files, one per package, or a key derived from the obfuscated file names of the group
  (the stage 3 names),
- **shared decryptors** (`--string-group <n>`, default 8): every N class files share one
  decryptor, and each group gets its own copy of it in a different hashed package under a
  different hashed name — deleting one class does not remove the protection,
- **math encryption** (`--math light|strong|insane`, default `strong`): every `int` and `long`
  constant in a method body is replaced with an equivalent arithmetic expression built from
  random operands — light `(a ^ b)`, strong `(a * b) + c`, insane `((a * b) + c) ^ d`. The
  value never changes (32/64-bit wrapping matches the original), and no helper class is
  needed because the expression is inlined where the constant was. `float` and `double` stay
  as they are, since rebuilding them from arithmetic could change rounding. An optional
  **PIN mode** (`--math-pin <code>`) keys the operands with that code plus the size of the
  number, the length of the class file and the number of class files in the jar, so the same
  code and jar reproduce the same output and a different code changes it,
- **junk code** (`--junk light|strong|insane`, default `strong`): dead arithmetic is added at
  the start of every method — light one block, strong two, insane four. Each block computes
  random `int`/`long` values and pops them; it never branches, allocates or touches a local,
  so stack map frames stay valid and behaviour is unchanged, while a decompiler shows fake
  calculations next to the real ones,
- **method renaming** (`--methods off|safe|full`, default `off`): `safe` renames private
  methods, which cannot take part in an override; `full` also renames non-private methods when
  every supertype is inside the jar, so an override group and all its call sites move together.
  Mixin, entrypoint, access widener, `Object`, serialization and enum methods keep their names,
- **field renaming** (`--fields off|safe|full`, default `off`): `safe` renames private fields,
  `full` also renames the other fields of a class whose name changed. `serialVersionUID` and
  access widener fields stay as they are; enum constants belong to stage 9,
- **enum constant encryption** (`--enums off|safe|full`, default `off`): `safe` gives the
  constant fields of a renamed enum opaque names, `full` also does it for an enum whose class
  is kept. Every reference in the jar is rewritten together. The name strings, and with them
  `name()`, `valueOf()`, `ordinal()`, `values()` and enum serialization, stay untouched, so
  configs and protocols keep working; only reflection on a constant field needs `--keep-members`,
- **Yarn mappings** (`--yarn yarn-1.21.11-v2.jar`, optional): reads Tiny v2 mappings — the Yarn
  `-v2` jar or a bare `mappings.tiny` — and treats every class and member they declare as
  Minecraft code, so a shaded copy keeps its name and its members; names are matched in every
  namespace, so official, intermediary and Yarn-named jars are recognised alike. The readable
  `named` name is written into the mapping file and the log. Without the flag nothing changes,
- `--keep-members owner#name` keeps one method, field or enum constant by name when reflection
  or a public API needs it,
- **old class files stay safe**: stages 5 and 6 skip any class file older than version 49
  (Java 5), where `ldc` of an `int` is not guaranteed, instead of risking a `VerifyError`,
- **keeps** the classes listed in `fabric.mod.json` (entrypoints), `*.mixins.json` and
  `*.accesswidener` — otherwise Fabric will not load the mod,
- never touches `net.minecraft.*`, `net.fabricmc.*`, `java.*`, `org.spongepowered.*`, etc.,
- writes a `mapping.txt` so production stack traces can be retraced,
- leaves annotations and mod metadata unchanged.

## Build

```bash
bash tools/setup-toolchain.sh   # JDK 21 + Gradle 8.10.2 into ~/.toolchain, no root needed
export JAVA_HOME=~/.toolchain/jdk-21*
~/.toolchain/gradle-8.10.2/bin/gradle build
```

Output: `cli/build/libs/elitejar.jar`. You can also use `./gradlew build`.

## Windows `.exe`

Every release includes two Windows launchers built with Launch4j. The jar is wrapped inside the
exe, so a single file is enough — no separate `elitejar.jar` next to it:

- `elitejar.exe` — console build. `elitejar.exe -file mod.jar ...` in `cmd` prints the same log
  the jar does; starting it with no arguments opens the GUI (with a console window behind it),
- `elitejar-gui.exe` — GUI build: double-click it and the window opens without a console.

Both need a JRE 8 or newer (`%JAVA_HOME%` first, then `PATH`). The exe is not code-signed, so
Windows SmartScreen may ask once — "More info" → "Run anyway".

Rebuild them from the fat jar:

```bash
bash tools/build-exe.sh   # -> dist/elitejar.exe, dist/elitejar-gui.exe
```

The script downloads Launch4j 3.50 into `/tmp` on first use and takes the icon from
`tools/windows/elitejar.ico`.

## CLI

```bash
java -jar elitejar.jar -file mod.jar
java -jar elitejar.jar -file mod.jar --strings insane --string-key name --string-group 4
java -jar elitejar.jar -file mod.jar --math insane --layer 2
java -jar elitejar.jar -file mod.jar --math insane --math-pin 4815162342
java -jar elitejar.jar -file mod.jar --junk insane --strings off
java -jar elitejar.jar -file mod.jar --methods full --fields full
java -jar elitejar.jar -file mod.jar --methods safe --keep-members com.example.Mod#setup
java -jar elitejar.jar -file mod.jar --enums full --fields full
java -jar elitejar.jar -file mod.jar --yarn yarn-1.21.11-v2.jar
java -jar elitejar.jar -file mod.jar -o mod-out.jar -m mapping.txt --dry-run -v
java -jar elitejar.jar -file mod.jar --keep "com.example.api.*" --seed 42
```

| Option | Meaning |
|---|---|
| `-file`, `-i`, `--input` | input jar (required) |
| `-o`, `--output` | output jar (default: `<name>-obf.jar`) |
| `-m`, `--mapping` | mapping file (default: `<output>.mapping.txt`) |
| `--keep <glob>` | keep a class name (repeatable) |
| `--rename <glob>` | force a rename even if autodetection keeps it |
| `--no-autodetect` | disable keep autodetection |
| `--layer <off\|1\|2>` | class encryption layer: `1` = SHA-256 package paths (default), `2` = SHA-256 of the class bytes as the class name, `off` = original packages |
| `--strings <off\|light\|strong\|insane>` | string encryption strength (default `strong`) |
| `--string-key <seed\|separate\|category\|name>` | decryptor key mode (default `separate`) |
| `--string-group <n>` | class files per decryptor (default 8) |
| `--math <off\|light\|strong\|insane>` | math encryption strength (default `strong`) |
| `--math-pin <code>` | math PIN mode: operands come from the code and the project shape (omit = off) |
| `--junk <off\|light\|strong\|insane>` | junk code strength (default `strong`) |
| `--methods <off\|safe\|full>` | method renaming (default `off`): `safe` = private only, `full` = hierarchy-aware |
| `--fields <off\|safe\|full>` | field renaming (default `off`): `safe` = private only, `full` = renamed classes |
| `--enums <off\|safe\|full>` | enum constant encryption (default `off`): `safe` = renamed enums only, `full` = every enum; `name()`/`valueOf()` stay valid |
| `--yarn <yarn-v2.jar\|mappings.tiny>` | Yarn (Tiny v2) mappings: classes and members they declare keep their names, readable names are noted in `mapping.txt` |
| `--keep-members <owner#name>` | keep a method, field or enum constant name (repeatable) |
| `--seed <n>` | name and key seed (same seed = same output) |
| `--dry-run` | print the plan, write nothing |
| `-v`, `--verbose` | log every keep/rename decision |

## Desktop GUI

Double-click `elitejar.jar` (or run it with no arguments) to open the window. Four tabs:

- **Main** — drop a mod jar anywhere on it (or click the drop zone): the window shows what it
  detected (loader, name, version, class/entrypoint/mixin counts) and where the output will go.
  Pick a class layer, a string strength, a key mode, the number of files per decryptor, a math
  strength (with an optional PIN), a junk strength, and the method/field/enum naming strength,
  then press **Obfuscate**. Seed, autodetect, dry-run, the keep/rename globs, the member keeps and
  the optional **Yarn mappings** file sit under **Advanced**. The Result card opens the output
  folder or copies the mapping path.
- **Logs** — every decision with the full run log, copy and clear buttons and auto-scroll.
- **Themes** — colour pickers for background, cards, text and accent, font family and size, plus
  Light/Dark/Slate presets. Changes apply immediately and are remembered.
- **Help** — the whole tool explained in English, Polish and Russian.

## Android

`elitejar-<version>.apk` is the same obfuscator on a phone, with the same four tabs. Pick a jar
with the system file browser, check the detected summary, choose a class layer, a string
strength, a key mode, the files per decryptor, a math strength (with an optional PIN), a junk
strength and the method/field/enum naming strength, then press the **Obfuscate** button pinned to the bottom of the screen. The OUTPUT card shows the selected folder together with its real path
(`Download/mods`); a taken name gets a numeric prefix (`2mod-obf.jar`, ...) and the mapping
follows the final name. The Result card can share the jar or copy the mapping. Themes offers
five palettes, accent swatches, four font families and a text size slider, and Help is the same
page in three languages. Everything is remembered between starts.

## Roadmap

- 0.0.0 — class renaming, CLI + desktop GUI, mapping.txt ✅
- 0.0.1 — Android app ✅
- 0.0.2 — Android refresh: dark theme, file picker, mod autodetection, output folder ✅
- 0.0.3 — hashed package paths from SHA-256 of the new class names ✅
- 0.0.4 — class encryption layers: layer 1 (package paths) and layer 2 (SHA-256 of the class
  bytes as the class name) ✅
- 0.0.5 — simpler UI on both platforms: drag & drop, mod summary, collapsed advanced options,
  result card, sticky action bar ✅
- 0.0.6 — Android output: full folder path and numbered file names instead of overwriting ✅
- 0.0.7 — app icon and logo (big ε with .jar) ✅
- 0.0.8 — string encryption (three strengths, four key modes, shared decryptors) and the
  Main/Logs/Themes/Help tabs with theme and font pickers and a trilingual help page ✅
- 0.0.9 — math encryption (three strengths, int and long constants as arithmetic expressions) ✅
- 0.1.0 — junk code (three strengths, dead arithmetic in every method; math and junk skip
  pre-Java-5 class files) ✅
- 0.1.1 — math PIN mode (optional code; operands from a sin/cos hash over the PIN, the size of
  the number, the class file length and the class count), on/off in CLI, GUI and APK ✅
- 0.2.0 — method renaming (stage 7) and field renaming (stage 8): off/safe/full, hierarchy-aware
  override groups, mixin/entrypoint/access widener/Object protection, member lines in
  `mapping.txt`, `--keep-members` ✅
- 0.3.0 — enum constant encryption (stage 9): off/safe/full, opaque constant field names with
  every jar reference remapped, `name()`/`valueOf()`/`ordinal()`/serialization untouched,
  `mapping.txt` lines and `--keep-members` support ✅
- 0.3.1 — the jar and the Android core now target Java 8 (class file 52), so
  `java -jar elitejar.jar` works on Java 8, 11, 17 and 21 instead of failing with
  `UnsupportedClassVersionError`; sources rewritten without records, switch expressions and
  pattern matching ✅
- 0.3.2 — the desktop GUI enables **Obfuscate** as soon as a jar is loaded (it stayed
  disabled until the first run, so the button could not be pressed at all), and the status bar
  says `Ready - press Obfuscate` ✅
- 0.3.3 — Yarn (Tiny v2) mappings: `--yarn` in the CLI and a **Yarn mappings** picker under
  Advanced in both GUIs. Every class and member the mappings declare is treated as Minecraft
  code and keeps its name — including a shaded copy under an unusual package — in all
  namespaces (official, intermediary, named). The mapping file gains a `# yarn` header and the
  readable `named` names, the log summarises what was recognised, and a Tiny v1 or non-Tiny
  file stops the run with a clear message ✅
- later — retrace CLI

Every update gets its own tag and GitHub release with `elitejar.jar` and the APK.
