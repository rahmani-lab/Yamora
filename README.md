<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/assets/yamora-lockup-dark.svg">
    <img alt="Yamora — Languages and beyond." src="docs/brand/assets/yamora-lockup-light.svg" width="320">
  </picture>
</h1>

**Yamora — Languages and beyond.**

A free, offline-first, AI-enhanced personal learning app with intelligent spaced repetition,
personalized practice, and learning analytics. Built for language learning and beyond.

| | |
|---|---|
| Maintainer / developer | Rahmani Lab |
| Category | Personal Learning Platform |
| Primary focus | Language learning |
| Secondary focus | General learning |
| Business model | Free |
| Architecture | Offline-first |
| Learning philosophy | Personalized & adaptive |
| AI philosophy | AI-enhanced, not AI-dependent |
| Application ID | `com.rahmanilab.yamora` |

> Premium by design.
> Free by principle.
> Intelligent by nature.
> Simple by intention.

> **Status.** Yamora is an independent, community-oriented, open-source project, developed in its
> own repository: <https://github.com/rahmani-lab/Yamora>. Its code began as a continuation of the
> LingoDo app (`rahmani-lab/Lexico`), which remains available as a separate project. The app is
> pre-release (not yet published on Google Play).

## Mission

Yamora aims to make effective, intelligent, and high-quality learning accessible to everyone,
regardless of their financial circumstances.

Starting with languages and extending beyond them, Yamora combines evidence-informed learning
techniques, thoughtful design, personalized practice, and optional AI assistance in a free and
open-source learning platform.

## Project commitments

These are the principles the project is built on and will be held to. The right-hand column says
what is already true of the code in this repository, so commitments are not mistaken for features.

| Commitment | Status in this repository |
|---|---|
| **Free forever** — no mandatory subscriptions, no paid feature tiers | Principle. Nothing in the app is paywalled. |
| **Open source** under the [MIT license](LICENSE) | In place. |
| **No advertisements** | The app contains no advertising SDK. |
| **No mandatory account** for core learning | Core learning works with no account or sign-in. |
| **No sale of user data** | The app contains no analytics or telemetry SDK and sends nothing to a Yamora server. |
| **Offline-first and privacy-first** | Study, review, search and backup are local. The network is used only for optional features you trigger (dictionary lookup, AI, translation-model download). |
| **AI-enhanced, not AI-dependent** | Optional and bring-your-own-key. Third-party AI providers may charge you directly; Yamora never proxies your key. |
| **Accessible regardless of financial circumstances** | Principle that guides scope and priorities. |
| **Community-oriented and welcoming to contributors** | Contributions are welcome through issues and pull requests. |

Planned work (see below) will be held to the same commitments.

Design documentation lives in [`docs/design/`](docs/design/): [Design Vision](docs/design/DESIGN_VISION.md),
[Design System](docs/design/DESIGN_SYSTEM.md) and [UI/UX Roadmap](docs/design/UI_UX_ROADMAP.md).
Their numeric values and proposals are **drafts pending approval**, not shipped specifications.

The Yamora wordmark, lockup and brand symbol are approved; see [`docs/brand/`](docs/brand/README.md)
for the identity and usage rules and [Android integration](docs/brand/ANDROID_INTEGRATION.md) for how
the app uses them. The new icons and brand placements have not yet been built or checked on a device.

> The app interface is **localized into 10 languages** — English (default), Persian, German, French,
> Spanish, Chinese, Japanese, Korean, Turkish and Arabic — with full **right-to-left** layout for
> Persian and Arabic, and Android 13+ per-app language selection. Card content — the meaning and
> example translations — can be written in **any language**. The brand name is always written
> "Yamora" in Latin script.

## Implemented today

- **Workspaces** — *Language* workspaces (source→target pair, TTS follows the target language) and
  *General* workspaces (Front/Back or Question/Answer cards for any subject). Decks, cards and
  Reading books are scoped to the active workspace.
- **Flashcards & decks** — rich cards (phonetics, definitions, several examples, synonyms,
  antonyms, collocations, word forms, notes, images), tags, search, duplicate detection, nested
  decks (book → lessons), a Browse screen with a flip-card viewer.
- **Spaced repetition** — Again / Hard / Good / Easy with a choice of **SM-2** or **FSRS**;
  every review is logged. Review modes: Word→Meaning, Meaning→Word, Type the word, Fill-in-the-blank.
- **Reading library** — books and chapters, an interactive reader (tap a word to look it up and
  save it to a deck), per-book vocabulary decks.
- **Optional AI enrichment** — bring-your-own-key auto-fill, Smart Practice drills that feed the
  review schedule, Writing coach, switchable providers. Keys are stored encrypted with the Android
  Keystore. The app stays fully usable with AI turned off.
- **Dictionary & lookup** — free dictionary source, local cache, ML Kit offline translation, and an
  optional system-wide "Yamora" text-selection lookup.
- **Statistics & reminders** — daily/weekly stats, accuracy, streak, study reminder notification.
- **Data portability** — CSV/JSON/Anki import & export, full JSON backup & restore, and
  **selective export/import** of decks and Reading books (with or without review progress) with an
  import preview. Everything goes through Android's document picker.
- **Look & feel** — Material 3 with five brand palettes (including the opt-in Indigo Mist) and four surface modes, accessible SRS
  colors, an in-app UI language switcher, and a collapsible Settings screen.

## Planned (not implemented)

- Deeper learning analytics (beyond the current statistics screen) and personalized recommendations.
- The Modern Premium visual refresh described in `docs/design/` (token system, component library,
  screen redesign, motion & haptics) — proposals only, awaiting approval.
- An iOS app (no technology decision has been made).
- Optional recorded dictionary audio, account-based cloud sync, home-screen widgets, per-user FSRS
  parameter optimisation.

---
## Features

### Flashcards
**Front of the card**
- English word or phrase, part of speech, and phonetic transcription (e.g. `/rɪˈzɪliənt/`)
- 🔊 Tap-to-play pronunciation (and a slow-playback button)
- Optional short pronunciation hint (e.g. `ri-ZIL-ee-uhnt`)

**Back of the card**
- Meaning (in any language) and a simple English definition
- Image (added from the gallery via the Android Photo Picker)
- **Multiple** example sentences, each with its own translation
- Synonyms, antonyms, and common collocations
- Personal note and the source/context where you first saw the word

### Card management
- Create, edit, and delete cards and decks
- Organise with decks and free-form **tags**; nest decks two levels deep (a **book** with **lessons**)
- Full-text search across words, meanings, definitions, notes, and sources
- **Duplicate detection** — warns when a word already exists in a deck
- First-class support for **phrases and phrasal verbs**, not just single words
- **Import & export** cards as CSV or JSON

### Study system
Four answers while reviewing — **Again / Hard / Good / Easy** — feed a spaced-repetition
scheduler that picks each card's next due date. You can choose between two schedulers in Settings:
the classic **SM-2** or **FSRS**. Every review is stored from day one (see
[Schedulers](#schedulers--sm-2--fsrs)).

### Data, backup & cloud
- **CSV / JSON import & export** of your cards, for sharing or migrating
- **Full backup & restore** — a complete JSON snapshot including schedules and the entire review
  history
- **Cloud backup** — all file access goes through Android's document picker, so a backup can be
  saved straight to Google Drive, Dropbox, or any storage provider on the device (and restored the
  same way)

### Language-learning extras
- Auto-play pronunciation when a card appears
- Choose an **American** or **British** accent (globally or per card)
- Show/hide the phonetic transcription
- Four review modes: **Word → Meaning**, **Meaning → Word** (reverse), **Type the word**, and
  **Fill-in-the-blank** (cloze from an example sentence)
- Typed answers are checked leniently against the correct word
- Slow pronunciation playback
- Browse **Difficult words** (cards that have lapsed repeatedly)
- Timed sessions (5 / 10 / 20 minutes, or unlimited)
- New-cards-per-day limit
- Daily / weekly stats, accuracy, and a study **streak**
- Daily study **reminder** notification (WorkManager)

---

## Tech stack

| Concern            | Choice                                           |
|--------------------|--------------------------------------------------|
| Language           | Kotlin                                           |
| UI                 | Jetpack Compose + Material 3                      |
| Architecture       | ViewModel + `StateFlow`, unidirectional data flow, Repository pattern |
| Persistence        | Room (SQLite)                                     |
| Preferences        | DataStore (Preferences)                          |
| Background work    | WorkManager                                      |
| Pronunciation      | Android `TextToSpeech`                            |
| Images             | Android Photo Picker + Coil                      |
| Dependency wiring  | Lightweight manual DI (`AppContainer`)           |

Minimum SDK 26 · Target SDK 34 · JDK 17.

---

## Architecture

Yamora follows the official Android app architecture: a **UI layer** (Compose screens + ViewModels)
that depends on a **data layer** (repositories over Room and DataStore), with a small **domain**
package for framework-independent logic (the scheduler and shared models).

```
com.rahmanilab.yamora
├── YamoraApplication / MainActivity
├── di/                      # AppContainer – manual DI, owns all singletons
├── domain/
│   ├── model/               # Rating, CardState, ReviewMode, Example, WordForm, Language, AiProvider…
│   ├── scheduler/           # Scheduler interface + Sm2Scheduler + FsrsScheduler (pure, tested)
│   └── autofill/            # AutoFillEngine interface + result models
├── data/
│   ├── local/               # Room: entities (incl. language_pairs), DAOs, converters, database + migration
│   ├── preferences/         # SettingsRepository (DataStore) + settings models
│   ├── repository/          # Deck / Card / Review / Stats / LanguagePair / AiConfig repositories
│   ├── security/            # SecureKeyStore (Android Keystore AES-GCM for BYOK keys)
│   ├── net/                 # HttpJson (HttpURLConnection GET/POST)
│   ├── autofill/            # 3-tier engine: DictionaryClient + LlmClient + AiEnricher + orchestrator
│   ├── practice/            # PracticeRepository (adaptive drills + SRS feedback loop)
│   ├── backup/              # ImportExportRepository (CSV / JSON / Anki) + full backup snapshot
│   └── DatabaseSeeder.kt    # First-run default pair + sample deck
├── tts/                     # PronunciationManager (TextToSpeech wrapper)
├── work/                    # ReminderWorker + ReminderScheduler
└── ui/
    ├── theme/ · navigation/ · components/
    ├── home/ · decks/ · editcard/ · review/ · browse/ · statistics/ · settings/
    ├── workspace/           # Language-pair manager
    ├── help/                # Help & onboarding center
    ├── practice/            # Smart Practice screen
    └── YamoraApp.kt         # NavHost + bottom navigation
```

The Room database file is still named `lingodo.db` (a deliberate storage contract kept from the
earlier brand; renaming it would orphan existing data) and is migrated non-destructively
(`MIGRATION_1_2` … `MIGRATION_8_9`).

ViewModels are created from the `AppContainer` via `viewModelFactory { initializer { … } }`, so
navigation arguments arrive through `SavedStateHandle` and no annotation-processing DI framework is
required.

### Data model
- `DeckEntity` — a collection of cards
- `CardEntity` — the word and all its content (structured lists such as examples and synonyms are
  stored as JSON via Room type converters, so a card can hold several of each)
- `CardScheduleEntity` — spaced-repetition state (due date, interval, ease, lapses…). It also keeps
  reserved, nullable `difficulty`/`stability` columns for a future FSRS scheduler
- `ReviewLogEntity` — an immutable record of every answer
- `TagEntity` + `CardTagCrossRef` — many-to-many tags

### Schedulers — SM-2 & FSRS
Two schedulers implement the same small, pure `Scheduler` interface and are selectable in Settings:

- **`Sm2Scheduler`** — a deterministic SM-2 (SuperMemo) variant with Anki-like learning steps and an
  ease factor.
- **`FsrsScheduler`** — an [FSRS](https://github.com/open-spaced-repetition) implementation
  (FSRS-5 default weights) that models memory as **difficulty**, **stability** and
  **retrievability**, producing more accurate intervals. The reserved `difficulty`/`stability`
  columns on the schedule table persist its state.

Both are pure functions (no Android/Room dependencies) and are covered by unit tests. Because
**every review is logged from day one**, switching schedulers — or retraining FSRS on your own
history later — never loses data.

---

## Building & running

Requirements: Android Studio (Koala or newer) with a JDK 17 and the Android SDK (compileSdk 34).

```bash
# Debug build
./gradlew assembleDebug

# Install on a connected device/emulator
./gradlew installDebug

# Run the unit tests
./gradlew testDebugUnitTest
```

Or simply open the project in Android Studio and press **Run**.

> This repository contains the complete source and Gradle wrapper. Dependencies are fetched from
> Google's Maven and Maven Central on the first build.

## Testing
- `Sm2SchedulerTest` — learning steps, graduation, interval growth, lapses, ease floor, previews
- `FsrsSchedulerTest` — memory-state init, monotonic intervals by grade, lapse handling, bounds
- `TextUtilsTest` — answer normalisation and cloze blanking
- `BundleLogicTest` — selective export/import planning, id remapping, progress stripping
- `RebrandCompatibilityTest` — `yamora` export file names, and legacy LingoDo/Lexico bundle/backup
  compatibility (format id `lingodo-bundle`, database file `lingodo.db`)

## Contributing
Yamora is community-oriented and welcomes contributors of every experience level: bug reports,
translations, accessibility feedback, documentation and code. Please open an issue to discuss a
change, or send a pull request. Keep changes focused, and keep the project commitments above
intact (offline-first, no ads, no mandatory accounts, privacy-first).

## Legacy names (compatibility)
Files exported by earlier builds (`lingodo-*.json`, `*.lingodo.json`, `lexico-*`) still import, and
the on-disk identifiers `lingodo.db`, the bundle format id `lingodo-bundle` and the Keystore alias
`lingodo_secret_key` are intentionally unchanged. Because the application ID changed, a build of an
earlier development version is a *separate app*: export a backup there and restore it in Yamora, and
re-enter any AI API keys.

---

## License
MIT — see [LICENSE](LICENSE). Copyright notices are preserved as written.
