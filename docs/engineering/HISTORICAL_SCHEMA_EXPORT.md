# Reproducing the historical Room schemas

The committed historical schemas (`app/src/test/resources/legacy/historical-schemas/`, with `PROVENANCE.md` and one
provenance record per build in `provenance/`) were exported by `.github/workflows/historical-schemas.yml`. This page
explains how a maintainer re-runs that workflow and checks its output against the committed files.

## What the workflow is

* **Manual only.** Its only trigger is `workflow_dispatch`. It never runs on pushes or pull requests, is not a
  required check, and does not change the ordinary CI (`android-ci.yml`).
* **Read-only:**
  * `permissions: contents: read`;
  * the checkout keeps no credentials;
  * no secrets;
  * no caching of any kind (`cache-disabled: true`; there is no build cache).
* **Historical commits are not modified.** Each of the 15 jobs checks out one commit of this repository's own history,
  detached, and runs only `:app:kspDebugKotlin` with that commit's own toolchain. The toolchain at every commit is
  Gradle 8.9 from its wrapper (`gradle-wrapper.jar` validated), AGP 8.6.1, Kotlin 2.0.21, KSP 2.0.21-1.0.28,
  Room 2.6.1, compileSdk 34 and JDK 17.
* **The matrix is fixed.** It holds the first and last commit of each version, plus a v9 control whose export must
  equal `app/schemas/.../9.json`.
* **Patched builds.** Four commits (`9a97aa0`, `64d2b74`, `697a24d`, `546b106`) never built as committed. For those
  commits only, the job applies the one-character apostrophe fix of `73a3159` to its working copy. It checks that this
  is the only change, and records the build as `PATCHED` together with the patch's sha256. Every other build is
  recorded as unmodified. Nothing is committed anywhere.

## Running it

The workflow can be dispatched once its file is on the default branch.

* **GitHub web interface:** **Actions → Historical Room schema export → Run workflow**, with branch `main`.
* **GitHub CLI:** `gh workflow run historical-schemas.yml --repo rahmani-lab/Yamora --ref main`

The branch only selects the workflow file. Every job builds its own fixed historical commit.

## Checking the result

Each job prints its provenance record and its exported schema into its log, as `FILE <name>| ` lines. It also uploads
them as the artifact `schema-v<version>-<which>`.

1. For each job, compare the `schema sha256:` line with the committed record
   `provenance/v<version>-<which>-<commit>.provenance.txt`. They must be equal.
2. For patched builds, the `resource patch sha256:` line must also equal the committed record, and the downloaded
   `.resource.patch` must equal the committed one.
3. The first and last commit of each version must give the same schema sha256. The v9 control must equal the
   committed `9.json`.
4. `HistoricalSchemaProvenanceTest` (JVM, part of the ordinary unit tests) checks the committed schema files against
   their committed records. It needs no workflow run.

Some lines legitimately differ between runs: `jdk`, `runner image` and `workflow run`. They describe the run
environment, not the schema. A different **schema sha256** is a real discrepancy. Report it; don't overwrite the
committed files.

If an artifact can't be downloaded, rebuild each file from the job log. Take the lines that start with `FILE <name>| `,
strip that prefix, and compare the result's sha256 with the recorded one, with or without a final newline.
