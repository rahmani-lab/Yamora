# Lexico 1a files (B2.0.3 fixtures)

Genuine files of the first Lexico builds (database v1, variant **1a**, commit `469b388` of this repository), the
ones that call a card's meaning `persianMeaning`:

| File | What it is | Written by (v1a code) |
|---|---|---|
| `full-backup.json` | full backup (`version` 1) | `ImportExportRepository.exportBackupJson()` — `BackupData` encoded with v1a's `Json` |
| `cards-export.json` | JSON card export | `exportCardsJson()` — `CardsExport` of `CardWithDetails.toExportDto()` |
| `cards-export.csv` | CSV card export | `exportCardsCsv()` — v1a's private `Csv.export` |
| `source/ImportExportRepository.kt.txt` | v1a's `ImportExportRepository.kt`, whole, unchanged | — (evidence for the extract) |

How they were made: the v1a classes (`BackupModels`, the entities, `CardWithDetails`, `Example`) are byte-for-byte
copies of commit `469b388` in `src/test/java/com/rahmanilab/lexico/`; v1a's private export code (`Csv`, `toExportDto`
and the `Json` configuration) is extracted unchanged into `LexicoV1aExportCode.kt`. The sample collection
(`LexicoV1aSamples`) is fed to that code. `LexicoV1aProvenanceTest` checks on every CI run that:
- the copies still have their 469b388 SHA-256;
- every extracted block occurs unchanged in the original file above;
- regenerating the fixtures gives these files byte for byte.

To check a copy yourself: `git show 469b388:app/src/main/java/com/rahmanilab/lexico/<path> | sha256sum`.

The very first generation ran outside Android Studio, with signature-compatible stand-ins for the Room annotations,
because Google's Maven repository was not reachable there. Those annotations have no effect on JSON or CSV output, and
CI compiles the same sources against the real Room annotations, regenerates the files and requires byte equality.
To regenerate after changing the samples: run the JVM tests with `YAMORA_WRITE_LEXICO_V1A_FIXTURES=1`.
