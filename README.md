# εlitεjαr

JAR obfuscator for Minecraft mods (Fabric 1.21.11). Version **0.0.3** — class renaming
with hashed package paths, that keeps everything the loader needs.

## What it does

- renames mod classes to short names (`Helper` → `bs`),
- moves them out of their original packages: each original package becomes a SHA-256 derived
  path (`com.example.mod` → `ab/cd`), so the old structure is gone while package-private access
  between the classes of one package still works,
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
| `--no-hash-packages` | keep the original packages instead of SHA-256 paths |
| `--seed <n>` | name generator seed (same seed = same names) |
| `--dry-run` | print the plan, write nothing |
| `-v`, `--verbose` | log every keep/rename decision |

## Desktop GUI

Double-click `elitejar.jar` (or run it with no arguments) to open a window with the same
options. It needs a graphical environment; without one it prints a message and exits.

## Roadmap

- 0.0.0 — class renaming, CLI + desktop GUI, mapping.txt ✅
- 0.0.1 — Android app ✅
- 0.0.2 — Android refresh: dark theme, file picker, mod autodetection, output folder ✅
- 0.0.3 — hashed package paths from SHA-256 of the new class names ✅
- 0.0.4 — string encryption
- 0.0.5 — junk code
- 0.0.6 — Yarn support
- later — retrace CLI

Every update gets its own tag and GitHub release with `elitejar.jar` and the APK.
