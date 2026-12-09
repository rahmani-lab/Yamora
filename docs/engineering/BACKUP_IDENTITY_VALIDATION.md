# Full-backup identity validation (follow-up to HD-16)

HD-16 refused full backups that name one **deck** id twice. This follow-up audits **every** persisted entity of the
full-backup format and refuses any repeated identity. It does so in both readers, so the confirmation preview, a
restore, a merge, a recovery restore and a selective import of a full backup all refuse such a file the same way,
**before** a safety backup is taken or anything is written. Nothing is deduplicated, renumbered or repaired. The backup
format and the schema are unchanged.

## 1. Audit

The identity of each table is its primary key or unique index in the v9 schema (`app/schemas/…/9.json`). The table
also shows what a restore's insert did with a repeated identity before this change.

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
* **Auto-generated id 0** means "no id". Room inserts each such row as a new one (`nullif(?, 0)`), so repeated zeros
  are not an identity conflict. A schedule's `cardId` is not auto-generated, so two schedules for card 0 are refused.
* **Historical formats.**
  * Tag names have been unique since Lexico v1 (`469b388`).
  * Workspaces were unique by languages from LingoDo (`c3eefdc`), and by languages and name since the workspace modes
    (`697a24d`). Every older backup satisfies today's wider key.
  * Every table's id has been its primary key since the version that introduced it.
  * No ambiguous historical identity was found, so no decision is pending.
  * Tested: the genuine Lexico 1a backup and the v1, v2 and v3 sample documents pass.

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

* **API 26:** 29 ms.
* **API 36:** 772 ms. That emulator runs debuggable code largely interpreted; the same jobs show its restores 3–4 times
  slower than API 26's.

In both cases the check is a small part of reading and restoring such a file. It runs off the main thread, in the
restore's checking phase. `BackupIdentityTest` measures the JVM cost at 200,000 cards and 1,000,000 review logs (in its
test report).

## 5. Tests

* **`BackupIdentityTest`** (JVM):
  * every identity repeated with differing records, and again with identical records;
  * several conflicts named, with three examples each;
  * auto-generated zeros allowed, while two schedules for card 0 are refused;
  * composite keys beyond 31 bits;
  * a valid backup with every kind of legitimate repeated reference;
  * the genuine historical fixtures;
  * both readers in both file formats giving the same verdict and reason;
  * the cost on a backup with 200,000 cards and 1,000,000 review logs.
* **`BackupIdentityRefusalTest`** (instrumented):
  * For every identity type, the preview, the restore and the merge (with a safety backup requested) refuse the file,
    and so does a recovery restore. After each refusal:
    * the database is unchanged, row for row;
    * no safety backup was taken;
    * exclusions and workspace are kept;
    * no restore is marked pending.
  * A valid backup with repeated references restores.
  * The cost on ART.
* `StreamingBackupReaderTest`, `RepeatedDeckIdBackupTest` and `hd16_…` keep passing with the generalised message.
* `RestoreSafetyTest.databaseErrorDuringInsertionRollsBack` used a repeated review-log id to cause a database error
  part-way through the inserts. That file is now refused before the database is touched, so the test raises the error
  with a trigger on the review-log insert instead. It still checks a genuine database error after the tables were
  cleared: everything is rolled back.
