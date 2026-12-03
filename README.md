# εlitεjαr

<img src="icon.png" alt="εlitεjαr icon" width="140">

JAR obfuscator for Minecraft mods (Fabric 1.21.11). Version **0.0.7** — class renaming with
two encryption layers and a UI that stays out of the way, that keeps everything the loader needs.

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
- **keeps** the classes listed in `fabric.mod.json` (entrypoints), `*.mixins.json` and
  `*.accesswidener` — otherwise Fabric will not load the mod,
- never touches `net.minecraft.*`, `net.fabricmc.*`, `java.*`, `org.spongepowered.*`, etc.,
- writes a `mapping.txt` so production stack traces can be retraced,
- leaves methods, fields, strings and mod metadata unchanged.

## Build

```bash
bash tools/setup-toolchain.sh   # JDK 21 + Gradle 8.10.2 into ~/.toolchain, no root needed
export JAVA_HOME=~/.toolchain/jdk-21*
~/.toolchain/gradle-8.10.2/bin/gradle build
```

Output: `cli/build/libs/elitejar.jar`. You can also use `./gradlew build`.

## CLI

```bash
java -jar elitejar.jar -file mod.jar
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
| `--seed <n>` | name generator seed (same seed = same names) |
| `--dry-run` | print the plan, write nothing |
| `-v`, `--verbose` | log every keep/rename decision |

## Desktop GUI

Double-click `elitejar.jar` (or run it with no arguments) to open the window. Drop a mod jar
anywhere on it (or click the drop zone): the window shows what it detected (loader, name,
version, class/entrypoint/mixin counts) and where the output will go. Pick a layer and press
**Obfuscate**. Seed, autodetect, dry-run and the keep/rename globs sit under **Advanced**; the
log stays collapsed until the first run. The Result card opens the output folder or copies the
mapping path, and the window remembers the last seed and layer. It needs a graphical
environment; without one it prints a message and exits.

## Android

`elitejar-<version>.apk` is the same obfuscator on a phone. Pick a jar with the system file
browser, check the detected summary, choose a layer and press the **Obfuscate** button that
stays pinned to the bottom of the screen. The OUTPUT card shows the selected folder together
with its real path (`Download/mods`). If a file with the chosen name already exists there, the
new one gets a numeric prefix: `2mod-obf.jar`, then `3mod-obf.jar`, and the mapping follows the
final name. The Result card can share the jar or copy the mapping, and the app remembers the
last output folder, file name and layer. Seed, autodetect, dry-run, keep and rename live under
**Advanced options**.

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
- 0.0.8 — string encryption
- 0.0.9 — junk code
- 0.1.0 — Yarn support
- later — retrace CLI

Every update gets its own tag and GitHub release with `elitejar.jar` and the APK.
