# B2.0.3 — Legacy Backup Compatibility (Lexico 1a `persianMeaning`)

**Status: approved and complete (PR #44, 2026-12-09).** Follows the investigation in `HISTORICAL_DATABASE_VERSIONS.md`
§6. The owner approved the whole resolution policy (§2), including refusing a conflicting file outright with no
conflict-resolution UI, and the fixture-generation and provenance-verification approach (§3).

## 1. The problem

The first Lexico builds (commit `469b388`, database v1 variant **1a**) called a card's meaning `persianMeaning`. A
later v1 build renamed it to `meaning` without changing the file formats' version, so every file those builds
wrote is read wrongly today:

| File | Before B2.0.3 | After |
|---|---|---|
| Full backup (`cards[].persianMeaning`) | **refused** ("damaged": `meaning` is required) | restored and merged with every meaning |
| JSON card export (`cards[].persianMeaning`) | imported with **empty meanings** — silent data loss | imported with every meaning |
| CSV card export (`persianMeaning` column) | imported with **empty meanings** — silent data loss | imported with every meaning |

## 2. The rule (read-only)

`persianMeaning` is read as the meaning; nothing is ever written under that name — exports and backups keep their
current format, and the backup format is not extended. For one card that has the old name
(`LegacyMeaning.kt`, `resolveMeaning`):

| `meaning` (or its accepted aliases) | `persianMeaning` | Result |
|---|---|---|
| absent | any text, including empty | the `persianMeaning` value |
| empty | non-empty | the `persianMeaning` value |
| any | empty | the `meaning` value |
| the same text, ignoring surrounding spaces | the same | the `meaning` value, as written |
| non-empty | non-empty and **different** | the **whole file is refused**, naming the card (and, for CSV, its position); nothing is restored, merged or imported |
| any | not text (number, `null`, object…) | the file is refused as malformed |

So a valid meaning is never dropped: either one value is empty or they agree, or the user is told which card has two
different meanings. No historical build wrote both names; such a file can only come from hand editing.

**Refused before anything is written, in every path.** Each reader resolves every card of the file before returning
anything: full restore and merge refuse the file while reading it (before the restore marker, the transaction or any
recovery backup), and the JSON and CSV imports refuse it before their first card is added. `LexicoV1aDeviceTest`
places the conflict on the **last** card of the genuine files and shows the database unchanged in all four paths.

The accepted aliases are the ones each reader already accepted before: `meaning` for full backups; `meaning`,
`back` and `answer` for JSON card exports; the CSV meaning column (`meaning`, `back`, `answer`, `definition`). The CSV
column is found whatever its case, as every other column.

Where it applies:
- **Full backup:** both readers, the streaming one used by restore and merge (`readFullBackup`) and the tree one used
  for detailed reasons (`checkFullBackup`), decode cards through `BackupCardSerializer`, so they still give the same
  verdict on every file.
- **JSON card export:** `parseCardsJson`, the same two shapes as before (a `CardsExport` object or a bare list).
- **CSV card export:** `Csv.parse`.

## 3. Genuine historical fixtures

`app/src/test/resources/legacy/lexico-v1a/` holds a full backup, a JSON card export and a CSV card export **written by
the original Lexico 1a code**:
- the v1a classes are byte-for-byte copies of commit `469b388`;
- v1a's private export code (`Csv`, `toExportDto`, its `Json` configuration) is extracted unchanged;
- both are compiled with the same Kotlin and kotlinx-serialization versions Lexico 1a used (2.0.21 / 1.7.3).

`LexicoV1aProvenanceTest` re-proves this on every CI run (SHA-256 of each copy, every extracted block against the whole
original file, and regenerated fixtures equal to the committed ones byte for byte); the folder's `README.md` says how
to check a copy by hand.

The sample collection covers what a 1a user could have:
- Persian meanings with ZWNJ, Persian digits and Persian punctuation;
- RTL text mixed with LTR words and direction marks;
- Latin diacritics and an emoji;
- commas, quotes and line breaks that need CSV quoting;
- a multi-line meaning and an **empty** meaning (v1a allowed one);
- tags, schedules and review history.

## 4. Verification

- `LexicoV1aCompatibilityTest` (JVM):
  - every card of each file comes back with **all** its contents (meaning, examples, lists, notes, tags, identifiers,
    timestamps…), not merely the right count;
  - both backup readers agree;
  - same, empty and conflicting meanings, malformed values (`null`, number, boolean, object, array), a missing
    meaning, truncated and malformed files;
  - JSON aliases, CSV header case, CSV conflicts with the card's position;
  - current backups and exports are written exactly as before, and files without the old name read exactly as before.
- `LexicoV1aDeviceTest` (instrumented, API 26 and 36), on an isolated database:
  - the genuine files are restored, merged twice (the second merge adds nothing) and imported as JSON and CSV;
  - every card in the database is compared field by field with the file itself (expected values read from the
    file's JSON, independently of the code under test);
  - a conflicting file leaves the database untouched and no restore marker behind.
- `LexicoV1aProvenanceTest` (JVM): the fixtures are genuine (§3).
- Every existing restore-safety, recovery-backup and concurrent-write test still runs unchanged.

## 5. Limitations

* **Files only.** A Lexico 1a *database* is not migrated (policy in `HISTORICAL_DATABASE_VERSIONS.md`: v1a is
  reconstructed for reference only; the supported migration chain starts at v1b).
* **A conflict refuses the whole file.** The user has to remove one of the two meanings of the named card and try
  again; nothing is guessed or merged automatically.
* **What the 1a formats never carried stays absent.** The 1a CSV export had no image or TTS-locale columns, so those
  come back as defaults, exactly as for any CSV import. The 1a full backup has no workspaces, so a restore creates the
  default workspace as for every backup without them.
* In a CSV conflict message, the card's position counts data rows in the file, after the header.
* Files mixing `meaning` with `back` or `answer` (without `persianMeaning`) keep their previous behaviour; they are not
  a historical format and are outside this fix.
