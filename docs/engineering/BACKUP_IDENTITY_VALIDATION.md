# Full-backup identity validation (follow-up to HD-16)

HD-16 refused full backups that name one **deck** id twice. This follow-up audits **every** persisted entity of the
full-backup format and refuses any repeated identity. It does so in both readers, so the confirmation preview, a
restore, a merge, a recovery restore and a selective import of a full backup all refuse such a file the same way,
**before** a safety backup is taken or anything is written. Nothing is deduplicated, renumbered or repaired. The backup
format and the schema are unchanged.

## 1. Audit

The identity of each table is its primary key or unique index in the current schema (`app/schemas/…/10.json` since B2.3; v10's parent foreign key adds no key, so the identities are those of v9). Every key
column is NOT NULL and compared exactly (no COLLATE). `BackupIdentitySchemaTest` reads the schema file and fails if a key
or a table is added without this check following it. The table also shows what a restore's insert did with a repeated
identity before this change.

| Format key | Table | Identity | Restore insert | Before: a repeated identity… |
|---|---|---|---|---|
| `languagePairs` | `language_pairs` | `id` (auto) **and** unique (`sourceCode`, `targetCode`, `name`) | REPLACE | silently replaced the earlier workspace (decks kept pointing at the replaced row) |
| `decks` | `decks` | `id` (auto) | REPLACE | silently replaced (HD-16; refused since #48) |
| `cards` | `cards` | `id` (auto) | REPLACE | silently replaced the earlier card. The cascade also deleted its schedule, history and links |
| `schedules` | `card_schedule` | `cardId` (one schedule per card; **not** auto) | REPLACE | kept the last schedule only |
| `tags` | `tags` | `id` (auto) **and** unique `name` (exact, binary collation) | REPLACE | replaced the earlier tag; the cascade deleted its card links |
| `cardTags` | `card_tag_cross_ref` | (`cardId`, `tagId`) | REPLACE | collapsed into one |
| `cardLinks` | `card_links` | (`cardId`, `linkedCardId`) | IGNORE | silently dropped |
| `reviewLogs` | `review_logs` | `id` (auto) | ABORT | the restore failed with an unexplained database error |
| `readingBooks` | `reading_books` | `id` (auto) | REPLACE | silently replaced |
| `readingChapters` | `reading_chapters` | `id` (auto) | REPLACE | silently replaced |

A merge looks records up by these identities, with the last record winning: decks, schedules and tag names by id. A
repeated identity there silently attached cards, schedules or tags to the wrong record. The dictionary cache and the
settings are not part of a full backup.

## 2. Rules

* **Refused:** any repeated identity of §1, whether the records differ or are **identical**.
  * Identical tag links, card links and schedules are refused too; they violate the key.
  * The tag-name and workspace-name keys compare exactly, as the database does: "verb" and "Verb" are two tags.
* **Not refused (legitimate repeated references):**
  * many review logs, tags or links for one card;
  * a link in both directions (A→B and B→A);
  * many cards per deck, many chapters per book;
  * two workspaces with the same languages and different names.
* **Zero ids follow the database.**
  * Room generates the `id` of seven tables: workspaces, decks, cards, tags, review logs, reading books and chapters.
    There, 0 means "not set". The insert stores `nullif(?, 0)`, a new row each time, so repeated zeros replace nothing
    and are accepted.
  * Keys Room does not generate are identities even when they are 0: a schedule's `cardId`, and the (card, tag) and
    (card, linked card) pairs.
  * The unique keys apply whatever the id: two tags with id 0 and one name are refused, and so are two workspaces with
    id 0 and the same languages and name.
  * A negative id is stored as given, so it is an identity.
  * **A reference to 0 never resolves** (B2.3). A generated id of 0 identifies no record: it may repeat, and the
    insert gives each such record a new id. So a card's deck 0, a schedule's, review log's, tag link's or card link's
    card 0, a tag link's tag 0, or a chapter's book 0 refers to nothing.
    * A **restore** treats such a reference like any reference to a record that is not in the backup, and refuses the
      file before writing anything. Before B2.3 it also failed, only later and less clearly, at the foreign key.
    * A **merge**, which resolves references by id inside the file, refuses the file too (`zeroIdReferenceProblems`).
      Otherwise one schedule or tag "for card 0" would attach to every card without an id.
    * A deck's **parent** 0 is a missing parent: the hierarchy repair makes the deck top-level
      (`V10_MIGRATION.md` §5).
    * Records with id 0 that nothing refers to stay accepted, as before.
    * Remaining, intentional legacy exceptions:
      * **soft** references to 0 (a reading book's or chapter's deck, a deck's or book's workspace) are kept as
        dangling references that the app already tolerates. They never resolve to a record, since no record keeps
        the id 0;
      * **non-zero** references to records missing from the file keep their established merge handling: cards go to
        an "Imported" deck, and a schedule or tag link for a card that is not in the file is not used;
      * a restore still refuses two **decks** with id 0 (HD-16's `repeatedDeckIds`), as it did before.
* **Historical identity semantics**, all accepted as before:

  | Semantics | Since | Identity check |
  |---|---|---|
  | Tag names compared exactly ("verb", "Verb", "VERB" are three tags) | Lexico v1 (`469b388`) | accepted; an exact repeat is refused |
  | Workspaces unique by languages | LingoDo (`c3eefdc`) | older backups satisfy today's wider key |
  | Same languages with different names, including the unnamed default (`""`) | workspace modes (`697a24d`) | accepted |
  | No workspaces, links or reading data (format 1) | Lexico v1 | accepted; the restore adds the default workspace |
  | Records whose generated id was never set (0) | every format | accepted (see above) |
  | `persianMeaning` cards (Lexico 1a) | Lexico 1a | accepted (`LegacyMeaning`); their ids are ordinary ids |

  Every table's id has been its primary key since the version that introduced it. No ambiguous historical identity
  was found, so no decision is pending. Tested: the genuine Lexico 1a backup and the v1, v2 and v3 sample documents
  pass.

## 2a. Scope: full backups, selective import and the selective bundle

| File | Read by | Identity check |
|---|---|---|
| **Full backup** ("Back up everything"; also recovery backups) | preview, restore, merge, recovery restore | every identity of §1, in both readers, before the safety backup and before any write |
| **Full backup, through "Import selection"** | `BundleRepository.parse` | the same check, before anything can be selected or written |
| **Selective bundle** ("Export selection", `format: "lingodo-bundle"`) | `BundleRepository.parse` | a repeated deck id is refused (B2.2a, `hasRepeatedDeckIds`) |
| Card exports (JSON, CSV, Anki) | card import | no ids; a card whose word and part of speech are already in its deck is skipped |

The selective bundle is a separate format with different identity semantics:
* Its ids are local to the file, and every record gets a new id on import.
* Cards, schedules and tags are nested inside their deck, so they carry no ids that could repeat.
* Deck ids are the only ids it references (parents, a book's deck, a chapter's deck), so they must be unique.
* Book ids only select books on the import screen. Two books with one id would be selected together and imported as two
  new books; nothing would be replaced.

**No partial writes.** Every refusal above happens while reading the file, before the recovery backup and before any
write. Restore, merge and selective import each write in one transaction, so a later failure rolls everything back.

## 3. Message

One reason lists every repeated identity, table by table. It gives a count and up to three representative identities,
ids only, never names or card contents:

> This backup is damaged: 2 card id(s) appear more than once (card 12, card 40); 1 tag name(s) are used by more than
> one tag (tags 5 and 9), so some records would silently replace others. Nothing can be restored or merged from it;
> use another backup. *(restore, merge and recovery restore add: "Your current data was not changed.")*

## 4. Cost

For each table, one primitive `LongArray` of its identities is sorted and scanned. That is 8 bytes per row, freed
before the next table. Composite keys are packed into one long when both parts fit in 31 bits, and hashed otherwise.
The peak extra memory is the largest table's array, typically the review logs: 8 MB per million logs. That is small
next to the decoded records the readers already hold, so the streaming reader's memory advantage is kept.

Time (`BackupIdentityRefusalTest`, debug build on the CI emulators) for 50,000 cards, 50,000 schedules, 50,000 tag
links, 49,999 card links and 200,000 review logs:

* **API 26:** 29 ms and 34 ms (two runs).
* **API 36:** 772 ms and 93 ms (two runs). That emulator varies a lot from run to run and runs debuggable code largely
  interpreted; the same jobs show its restores 3–4 times slower than API 26's.

In both cases the check is a small part of reading and restoring such a file. It runs off the main thread, in the
restore's checking phase. `BackupIdentityTest` measures the JVM cost at 200,000 cards and 1,000,000 review logs (in its
test report).

The streaming reader's memory is unchanged. On an 11.6 MB backup the heap grew by 11.3–12.5 MB with this check, against
10.9–13.2 MB on main, and against 84–100 MB when the file is read as text plus a JSON tree.

## 5. Tests

* **`BackupIdentityTest`** (JVM):
  * every identity repeated with differing records, and again with identical records;
  * several conflicts named, with three examples each;
  * zero ids accepted in all seven generated-id tables and in both readers, while zero keys that are not generated,
    unique keys on rows without an id, and negative ids are identities;
  * the historical identity semantics of §2;
  * composite keys beyond 31 bits;
  * a valid backup with every kind of legitimate repeated reference;
  * the genuine historical fixtures;
  * both readers in both file formats giving the same verdict and reason;
  * the cost on a backup with 200,000 cards and 1,000,000 review logs.
* **`BackupIdentitySchemaTest`** (JVM): the checked identities are exactly the primary keys, generated-id flags and
  unique indices of the newest schema file (`10.json` since B2.3), all NOT NULL and without COLLATE; every table is either in a full backup or explicitly not.
* **`BackupIdentityRefusalTest`** (instrumented):
  * For every identity type, the preview, the restore and the merge (with a safety backup requested) refuse the file,
    and so does a recovery restore. After each refusal:
    * the database is unchanged, row for row;
    * no safety backup was taken;
    * exclusions and workspace are kept;
    * no restore is marked pending.
  * Selective import of a full backup refuses every identity type. A selective bundle passes, and a bundle repeating a
    deck id is refused. Nothing is written.
  * A valid backup with repeated references restores.
  * The cost on ART.
* `StreamingBackupReaderTest`, `RepeatedDeckIdBackupTest` and `hd16_…` keep passing with the generalised message.
* `RestoreSafetyTest.databaseErrorDuringInsertionRollsBack` used a repeated review-log id to cause a database error
  part-way through the inserts. That file is now refused before the database is touched, so the test raises the error
  with a trigger on the review-log insert instead. From inside the transaction the test checks that the error comes
  after real changes: the tables were emptied, and the backup's decks and cards had replaced the original ones. Then it
  checks that every original row is back.
