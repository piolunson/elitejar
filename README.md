# εlitεjαr

Obfuscator JAR-ów dla modów Minecraft (Fabric 1.21.11). Wersja **0.0.0** — rename klas
z autodetekcją tego, czego wymaga loader.

## Co robi

- przemianowuje klasy moda na krótkie nazwy (`Helper` → `a`),
- **zachowuje** klasy wymienione w `fabric.mod.json` (entrypoints), `*.mixins.json`
  i `*.accesswidener` — inaczej Fabric nie załaduje moda,
- nie rusza `net.minecraft.*`, `net.fabricmc.*`, `java.*`, `org.spongepowered.*` itd.,
- zapisuje `mapping.txt`, żeby odczytać stack trace'y z produkcji,
- nie zmienia metod, pól, stringów ani metadanych.

## Build

```bash
bash tools/setup-toolchain.sh   # JDK 21 + Gradle 8.10.2 do ~/.toolchain (bez roota)
export JAVA_HOME=~/.toolchain/jdk-21*
~/.toolchain/gradle-8.10.2/bin/gradle build
```

Wynik: `cli/build/libs/elitejar.jar`.

## CLI

```bash
java -jar elitejar.jar -file mod.jar
java -jar elitejar.jar -file mod.jar -o mod-out.jar -m mapping.txt --dry-run -v
java -jar elitejar.jar -file mod.jar --keep "com.example.api.*" --seed 42
```

| Opcja | Znaczenie |
|---|---|
| `-file`, `-i`, `--input` | wejściowy jar (wymagane) |
| `-o`, `--output` | wyjściowy jar (domyślnie `<nazwa>-obf.jar`) |
| `-m`, `--mapping` | plik mapowania (domyślnie `<wyjście>.mapping.txt`) |
| `--keep <glob>` | zachowaj nazwę klasy (można wielokrotnie) |
| `--rename <glob>` | wymuś rename mimo autodetekcji |
| `--no-autodetect` | wyłącz autodetekcję keep |
| `--seed <n>` | ziarno generatora nazw (ten sam seed = te same nazwy) |
| `--dry-run` | pokaż plan, nic nie zapisuj |
| `-v`, `--verbose` | log każdej decyzji keep/rename |

## GUI

Dwuklik na `elitejar.jar` (albo `java -jar elitejar.jar` bez argumentów) otwiera okno
z tymi samymi opcjami. Wymaga środowiska graficznego; w konsoli bez DISPLAY wypisze
komunikat i wyjdzie.

## Roadmap

- 0.0.0 — rename klas, CLI + GUI, mapping.txt ✅
- 0.0.1 — string encryption
- 0.0.2 — junk code
- 0.0.3 — Yarn
- później — APK na Androida, retrace, releases
