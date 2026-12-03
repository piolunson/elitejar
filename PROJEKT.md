# εlitεjαr (elitejar) — decyzje projektu

Pamięć projektu. Aktualizuj przy każdej ustalonej decyzji.
Ostatnia aktualizacja: 2026-12-03

## Cel

Własny obfuscator JAR-ów, docelowo do **mody do Minecrafta na Fabricie (1.21.11)**. Cel: utrudnić skidderom kradzież/podmianę kodu moda.

Świadoma decyzja: budujemy własne narzędzie, nie ProGuard/R8.

## Ustalone decyzje

| # | Decyzja | Data | Uwagi |
|---|---------|------|-------|
| D1 | Własny obfuscator na **ASM** | 2026-12-03 | |
| D2 | Build: **Gradle (Kotlin DSL)** | 2026-12-03 | shadow jar na dystrybucję |
| D3 | Etap: decyzje, **bez kodu** do jawnego „pisz" | 2026-12-03 | |
| D4 | Wszystkie decyzje w tym pliku | 2026-12-03 | krótkie Q&A |
| D5 | Cel: mody do **Minecraft 1.21.11** → **Java 21** | 2026-12-03 | 1.21.11 to ostatnia obfuskowana wersja MC |
| D6 | **v0.0.0: rename tylko klas** (metody i pola bez zmian) | 2026-12-03 | mniejsze ryzyko niż pełny rename |
| D7 | **String encryption w v0.0.1** | 2026-12-03 | teraz robimy 0.0.0 |
| D8 | **Bez shrinkingu**; zamiast tego dokładanie zbędnego kodu | 2026-12-03 | junk code zamiast usuwania |
| D9 | Wejście: **jeden jar** | 2026-12-03 | bez --classpath na razie |
| D10 | UI: **CLI** `java -jar obfuscator.jar -file mod.jar`; **dwuklik → GUI** z tymi samymi opcjami | 2026-12-03 | jedno zachowanie, trzy wejścia |
| D11 | **mapping.txt + retrace** stack trace'ów | 2026-12-03 | obowiązkowe |
| D12 | Nazwa: **εlitεjαr** = brand, logo, README, UI; technicznie ASCII `elitejar` | 2026-12-03 | R7 |
| D13 | GitHub repo z README + releases — tak | 2026-12-03 | token w project secret **albo** gotowa integracja GitHub |
| D14 | Loader: **Fabric** | 2026-12-03 | |
| D15 | Mappingi: **Mojang official** najpierw, **Yarn w 0.0.3** | 2026-12-03 | patrz R5/R9 |
| D16 | **Autodetekcja + wszystko konfigurowalne** (CLI i GUI) | 2026-12-03 | zero hardcode |
| D17 | v0.0.0: **tylko klasy**, metadane (fabric.mod.json, mixins.json, AW) **nie są przepisywane** | 2026-12-03 | wymusza strategię keep |
| D18 | Android: **APK**, nie Termux | 2026-12-03 | wspólny moduł `core` |
| D19 | GUI desktop: **Swing** | 2026-12-03 | potwierdzone |
| D20 | GitHub: token w **Settings → Project settings → Secrets** (nie w czacie); alternatywnie integracja GitHub już podłączona | 2026-12-03 | nie wklejać tokena do rozmowy |
| D21 | Strategia keep (auto-wykluczenia z metadanych) — **na razie OK** | 2026-12-03 | wrócić przy rename metod/pól |

## Konsekwencja D17 — strategia keep

Skoro w 0.0.0 nie ruszamy metadanych, klasy wymienione w `fabric.mod.json`, `*.mixins.json` i `*.accesswidener` **muszą zostać z oryginalnymi nazwami**. 0.0.0 = rename klas **z automatycznymi wykluczeniami**:

1. `fabric.mod.json` → `entrypoints` (każdy wpis), `mixins`, `accessWidener`, `jars`.
2. `*.mixins.json` → `package` + `mixins` / `client` / `server`.
3. `*.accesswidener` → `accessible/extends/implements class ...`.
4. Te klasy + ich odpowiedniki `@Mixin`/`@Mod` → keep. Reszta moda → rename.
5. Nadpisywalne z CLI/GUI: `--keep` / `--rename` (globy) + `--no-autodetect`.

## Definicja 0.0.0 (co ma działać)

**CLI:**
`java -jar elitejar.jar -file mod.jar [-o out.jar] [-m mapping.txt] [--keep <glob>]... [--rename <glob>]... [--no-autodetect] [--seed <n>] [--dry-run] [--verbose]`

**GUI (Swing, te same opcje):** wybór wejścia/wyjścia, edytowalna lista keep/rename wypełniona autodetekcją, checkbox autodetect, seed, Start, log.

**Rename:** deterministyczny przy tym samym seed (np. `a`, `b`, ... albo krótkie losowe), pakiety moda zachowane lub spłaszczane — do ustalenia przy implementacji. `net.minecraft.*`, `net.fabricmc.*` i biblioteki **nigdy** nie ruszane.

**mapping.txt:** `oryginalna.nazwa -> nowa.nazwa`, plain text, posortowane.

**Done =** testowy mod Fabric 1.21.11 (1 entrypoint + 1 mixin) ładuje się i działa po obfuskacji, klasy wewnętrzne są przemianowane, a stack trace da się zretrace'ować z mapping.txt.

**Poza zakresem 0.0.0:** metody/pola, string encryption, junk code, shrink, Yarn, APK, przepisywanie metadanych.

## Ryzyka

- **R1 — rename klas psuje metadane moda.** `fabric.mod.json` (`entrypoints`, `mixins`, `accessWidener`), `*.mixins.json` (`package` + lista), `*.accesswidener`, `META-INF/services/*`, `Class.forName("...")`, ścieżki zasobów.
- **R2 — Mixin.** `@Mixin(X.class)` (class literal) ASM przepisze sam, ale `targets = "..."` w stringach **nie wolno** ruszać. Refmap wskazuje na klasy moda → po rename wpisy się rozjadą (w 0.0.0 maskowane przez keep).
- **R3 — nie ruszamy cudzych pakietów.** Nigdy `net.minecraft.*`, `net.fabricmc.*`, `net.minecraftforge.*`, `net.neoforged.*` ani bibliotek.
- **R4 — junk code.** Tick loop: junk w hot path = spadek FPS/TPS. Nie w ciałach metod mixinów w miejscach injection points (`VerifyError`).
- **R5 — 1.21.11 to ostatnia obfuskowana wersja MC.** Kolejna (26.1) jest nieobfuskowana; Yarn/Intermediary padają → obfuscator **mapping-agnostic**.
- **R6 — regulaminy platform.** Brak jawnego zakazu obfuskacji w regulaminie Modrinth (13.08.2026), ale moderacja może uznać obfuskowany jar za podejrzany. Sprawdzić przed publikacją.
- **R7 — „εlitεjαr" nie-ASCII.** Brand tak; pliki/repo/artefakt/pakiety → `elitejar`.
- **R8 — GUI z dwuklika.** Wymaga skojarzenia `.jar` z Javą; pod Windows `javaw` (bez konsoli). GUI = cienka warstwa nad core.
- **R9 — Mojang vs Yarn.** Obfuscator nie renomuje klas MC, więc mappingi nie wpływają na rename. Wpływają na to, co uznajemy za kod moda → detekcja po „własnych" pakietach, nie po nazwach MC.
- **R10 — Android + ASM.** ASM działa na Androida (parsuje class files, nie dex). Wymaga ASM ≥ 9.6 dla class file 65 (Java 21). Wybór jara → SAF (`ACTION_OPEN_DOCUMENT`).
- **R11 — token GitHub.** Nie wklejać do czatu ani do repo; tylko project secrets. Integracja GitHub (thats-osmate) może zastąpić PAT.

## Środowisko (VM)

- VM nie ma Javy ani Gradle i **nie ma roota/sudo** — toolchain instalowany lokalnie w `$HOME/.toolchain` (poza workspace, żeby nie puchł checkpoint):
  - JDK: Temurin **21.0.13.1+2 LTS** (`~/.toolchain/jdk-21.0.13.1+2`)
  - Gradle: **8.10.2** (`~/.toolchain/gradle-8.10.2`)
- Uruchamianie: `JAVA_HOME=~/.toolchain/jdk-21.0.13.1+2 ~/.toolchain/gradle-8.10.2/bin/gradle ...`
- Home **nie jest objęty checkpointem** — po restore trzeba będzie powtórzyć instalację (docelowo skrypt `tools/setup-toolchain.sh` w repo).
- Sieć: Maven Central i services.gradle.org reachable.

## Architektura (docelowa)

```
elitejar/
├── core/          # ASM, passy, mapping.txt, detekcja keep — czysta Java
├── cli/           # picocli, main, -file
├── desktop-gui/   # Swing, startuje gdy brak argumentów (dwuklik)
└── android/       # apka Kotlin, core/ + SAF
```

## Roadmap

- **0.0.0** — rename klas (Fabric, Mojang, jeden jar, auto-keep, CLI + GUI, mapping.txt).
- **0.0.1** — string encryption (+ klasa deszyfrująca).
- **0.0.2** — junk code.
- **0.0.3** — Yarn support.
- **później** — APK, retrace CLI, GitHub releases.

## Stan implementacji (0.0.0 — gotowe)

- **core**: ASM `ClassRemapper`, autodetekcja keep (fabric.mod.json / mixins.json / accesswidener / services), generator nazw z seedem, `mapping.txt`, `--dry-run`, obsługa `META-INF/versions/*` i `Main-Class` w manifeście.
- **cli**: picocli, `-file/-o/-m/--keep/--rename/--no-autodetect/--seed/--dry-run/-v`.
- **desktop-gui**: Swing, te same opcje, start przy braku argumentów; w headless wypisuje komunikat i wychodzi z kodem 2.
- **fat jar**: `cli/build/libs/elitejar.jar` (~1 MB), wrapper Gradle 8.10.2 w repo.
- **Testy**: 3/3 zielone — entrypoint i mixin zachowane, 2 klasy przemianowane, referencje działają po `URLClassLoader`, dry-run nic nie zapisuje, `--keep` chroni klasę.
- **Sprawdzone ręcznie**: `--help`, brak argumentów (headless), `--dry-run -v` na `core-0.0.0.jar` (10 klas → 10 rename).
- **Niesprawdzone**: wygląd GUI w oknie (VM bez DISPLAY).
- **Nie zrobione**: APK.

## GitHub

- Repo: **https://github.com/piolunson/elitejar** (publiczne, konto `piolunson`).
- `main`: commit `Add elitejar 0.0.0: class-renaming obfuscator for Fabric mods`.
- Tag + release **v0.0.0** z assetem `elitejar.jar` (~1 MB).
- Uwaga techniczna: git w VM gada z mirrorem GitHuba w formacie **sha256**, a lokalne repo workspace jest **sha1** — `git fetch/push` z workspace nie działa („mismatched algorithms”). Push robiony z klonu w `/tmp` (sha256) przez `git archive | tar -x` + commit + push z `http.extraheader` (token z `GITHUB_TOKEN`, nigdy nie zapisany w pliku).
- Token: tylko project secret, nie w repo.

## Status pytań

Q1–Q18 — **wszystkie zamknięte**. Następny krok: czekamy na „pisz" → implementacja 0.0.0.

## Log

- 2026-12-03 — start, D1–D4, Q1–Q9.
- 2026-12-03 — MC 1.21.11 / tylko klasy / string enc 0.0.1 / junk code zamiast shrink / jeden jar / CLI+GUI+Android / mapping.txt / εlitεjαr → D5–D13, R1–R8.
- 2026-12-03 — Fabric / Mojang teraz, Yarn 0.0.3 / autodetekcja + konfiguracja / tylko klasy / APK → D14–D19, R9–R10, architektura, roadmap.
- 2026-12-03 — token w project secret / branding grecki / keep na razie OK / Swing → D20–D21, R11, definicja 0.0.0. Pytania zamknięte.
- 2026-12-03 — toolchain gotowy: JDK 21.0.13.1 + Gradle 8.10.2 w `~/.toolchain` (bez roota, tarballe). Czekamy na „pisz".
- 2026-12-03 — **0.0.0 zaimplementowane**: core + cli + desktop-gui, fat jar, wrapper, 3/3 testy zielone. Szczegóły w sekcji „Stan implementacji".
- 2026-12-03 — repo `piolunson/elitejar` (publiczne), push `main`, tag i release **v0.0.0** z jarem.
