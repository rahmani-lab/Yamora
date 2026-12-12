# Build-exported historical Room schemas

Every file here was **exported by Room** while building the original commit with that commit's own toolchain, in the
isolated workflow `.github/workflows/historical-schemas.yml` (PR #59; run
[48947632585](https://github.com/rahmani-lab/Yamora/actions/runs/48947632585)). Nothing here was written by hand,
and no historical commit or repository was modified. The raw provenance record of every build is in `provenance/`.
`HistoricalSchemaProvenanceTest` (JVM) verifies each file against it.

**Toolchain at every commit** (from each commit's own files): Gradle 8.9 (its wrapper; `gradle-wrapper.jar` validated
against Gradle's published checksums), AGP 8.6.1, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Room 2.6.1, compileSdk 34,
JDK 17 (Temurin 17.0.21.1), on GitHub's `ubuntu26 20261129.15.1` runner image. Each job ran `:app:kspDebugKotlin`.

## Files

| File | Database version | Source commit | Build | Schema sha256 | Identity hash |
|---|---|---|---|---|---|
| `v1a.json` | 1 (1a) | `469b3880dc028be460acf7bbf5b7211644da8591` | unmodified | `84274ea65dd5bc46e9ab18c4213286ec0e9580620fe17e6aab2a4298f502594b` | `97e41bdd65a02b8931471cbb1cba4428` |
| `v1b.json` | 1 (1b) | `43fc869656893de4c5ea427cec83eec5019cc2e1` | unmodified | `6509f4aac388c6a9ed1fffa07eff5d4521a025e9dfe924b80559ff3d7e4bd597` | `353d2e409d1fd280d06c26509815c0c0` |
| `v2.json` | 2 | `7c730c42ee3cc9e6f414af4df8fb8eb55b04d880` | unmodified | `537c60c42c866e65a93d3b56ab78138a1d9abc810a182e4a4d88bf88e44562c6` | `d11eeab28b9a617ce74faa9c161ebbf2` |
| `v3.json` | 3 | `6dce8f8544aa1c0a5dbfc89e061279db1f30e86f` | unmodified | `2be8e1cb56adb2ae99fd8345fd268c6fa9d2e1813f92214349e81d4dc5aa6107` | `5721f9840d4a6ac67755979883159fa0` |
| `v4.json` | 4 | `738911c4d67854bdd022a841b2e1f8b9e6c662c0` | unmodified | `1f3aa90157ea23d95ba544ca2624c28a99296798d18ebd4fe8ee312b4a63d7b9` | `12597b2897d9475c4646be20dc9ab739` |
| `v5.json` | 5 | `64d2b74607f6b921561c7078f7bcb296295f00fa` | **patched** | `adfdc14bd90a13242abc600403ecdd073d90f08346085fc10658b31e64d21af1` | `8e93f1aab083b6e15200f1a80d39bb4e` |
| `v6.json` | 6 | `697a24d5b04a1fe418a8ae2a4c1fdd6b28cf71c1` | **patched** | `6d5a1276bde384202f6113678b5740f62e3b4b84207362148e525070ae751a79` | `b8d07d769648bb9b7e28c963f107365c` |
| `v7.json` | 7 | `73a3159846998aa92c3421000211a406c774c4c1` | unmodified | `c67cdaaeec261981ac04fca8c21727550a7e4047564e345276e78f83b27d3cd3` | `b741bfe6d4ba46175b33a54f6d03258f` |
| `v8.json` | 8 | `faae38a2163f73c55e081b3e7d32ef95fb1f5365` | unmodified | `b6cd9b280dc9205d0a08fd85c4ef8f3b384a3ef882205bfd40c3c6beeb34e993` | `82791108ff575272f85160760a703fec` |

## Every build, and what they prove

| Version | Commit | Date | Subject | Build | Schema sha256 | Attempt |
|---|---|---|---|---|---|---|
| 1a (only) | `469b388` | 2026-07-23 | Add Lexico: professional Android English flashcard app | unmodified | `84274ea65dd5bc46…` | 1 |
| 1b (only) | `43fc869` | 2026-07-23 | Make the meaning field language-neutral | unmodified | `6509f4aac388c6a9…` | 1 |
| 2 (first) | `c3eefdc` | 2026-07-29 | LingoDo upgrade: multi-language workspaces, word forms, auto-fill scaf | unmodified | `537c60c42c866e65…` | 1 |
| 2 (last) | `7c730c4` | 2026-07-30 | Fix TTS locale resolution for non-English cards | unmodified | `537c60c42c866e65…` | 1 |
| 3 (first) | `6d6a4f7` | 2026-07-30 | Add nested decks (books → lessons) with combined study | unmodified | `2be8e1cb56adb2ae…` | 1 |
| 3 (last) | `6dce8f8` | 2026-08-07 | Sprint fixes: POS-aware auto-fill, strict practice language, deck cont | unmodified | `2be8e1cb56adb2ae…` | 1 |
| 4 (first) | `738911c` | 2026-08-07 | Add free-form cards and concept clusters (linked cards) | unmodified | `1f3aa90157ea23d9…` | 2 |
| 4 (last) | `9a97aa0` | 2026-08-11 | Add AI Writing & Grammar coach and a flip-card viewer in Browse | **patched** | `1f3aa90157ea23d9…` | 1 |
| 5 (only) | `64d2b74` | 2026-12-01 | Add Reading library, writing prompts, search cursor fix and word+POS d | **patched** | `adfdc14bd90a1324…` | 1 |
| 6 (only) | `697a24d` | 2026-12-01 | Add workspace modes, cross-workspace word saving and system-wide quick | **patched** | `6d5a1276bde38420…` | 1 |
| 7 (first) | `546b106` | 2026-12-01 | Add OpenRouter, editable models, fallback provider, clearer AI errors  | **patched** | `c67cdaaeec261981…` | 1 |
| 7 (last) | `73a3159` | 2026-12-01 | Fix build errors: escape apostrophe, graphicsLayer import, ExposedDrop | unmodified | `c67cdaaeec261981…` | 1 |
| 8 (first) | `7e2dd6a` | 2026-12-01 | Offline ML Kit translation, book/chapter decks, quick-lookup audit, Sp | unmodified | `b6cd9b280dc9205d…` | 1 |
| 8 (last) | `faae38a` | 2026-12-02 | Bottom nav: single-line compact labels and shorter long labels | unmodified | `b6cd9b280dc9205d…` | 2 |
| 9 (control) | `85ba23a` | 2026-12-02 | Scope Reading books per workspace; crisper card titles in light themes | unmodified | `19ab7a6574cc8216…` | 2 |

* **One schema per version.** v2, v3, v4, v7 and v8 were each built at their first and last commit, and every pair is
  byte-identical.
* **The method is right.** The v9 control (`85ba23a`) is byte-identical to the committed, build-exported
  `app/schemas/…/9.json`, identity hash `83d8751e0ac053289fa225cdedee5bb8` included.
* **The source reconstruction of v1b used before** (B2.3's first round) is statement for statement identical to the
  build export: all 14 creation statements match. It is no longer used; the tests now use `v1b.json`.
* **v1a** (`469b388`, `cards.persianMeaning`) is kept **for reference only**. It is not on any database migration path,
  because it is a different application id; Lexico 1a data reaches Yamora through backup files (`lexico-v1a/`).

## The four patched builds (an honest exception)

Four commits never built as committed: `9a97aa0` (v4, last), `64d2b74` (v5, its only commit), `697a24d` (v6, its only
commit) and `546b106` (v7, first). Their own `app/src/main/res/values/strings.xml` has an unescaped apostrophe in
`settings_dictionary_desc` ("publisher's"), and resource compilation rejects it. The next commit that touched it,
`73a3159` ("Fix build errors: escape apostrophe, …"), fixed exactly that, with one character ("publisher\'s").

For those four builds the workflow applied that same one-character fix to the job's working copy. It was never
committed anywhere. The workflow checked that it was the only change and kept the patch (`provenance/*.resource.patch`,
its sha256 recorded). The entity and database sources, which are all that Room's export reads, are unmodified.

Cross-checks:
* patched `9a97aa0` = unmodified `738911c` (v4);
* patched `546b106` = unmodified `73a3159` (v7).

Both pairs are byte-identical, so the patch does not touch the schema. **v5 and v6 have no commit that builds
unmodified**: their files are labelled *patched build* and are not claimed as unmodified builds.
