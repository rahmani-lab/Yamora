# Building and testing on Windows

## Line endings of byte-exact files

**Finding** (owner, 2026-12-18, during the Home statistics acceptance on Windows):
* Git for Windows (`core.autocrlf=true`) converted LF to CRLF on checkout.
* Six provenance tests failed in `LexicoV1aProvenanceTest` and `HistoricalSchemaProvenanceTest`: the files they hash
  no longer had their recorded bytes.
* Changing the local Git configuration and running `git checkout-index` did not rewrite the files already checked out.
* A fresh worktree with `core.autocrlf=false` and `core.eol=lf` passed.

**Fix:** `.gitattributes` marks the byte-exact files `-text`, so Git never converts their line endings, whatever
`core.autocrlf` or `core.eol` says. The files are:
* `app/src/test/java/com/rahmanilab/lexico/**`: the verbatim Lexico 1a sources;
* `app/src/test/resources/legacy/**`:
  * the legacy fixtures;
  * the build-exported historical schemas;
  * their provenance records and resource patches;
* `app/schemas/**`: Room's exported schemas.

**Not changed:** no file content, no hash, no fixture, no schema and no test. All 47 files were already committed with
LF and no carriage return; `git add --renormalize .` changes nothing. Every other text file keeps its usual Windows
conversion.

**Verified** (Linux, `git clone -c core.autocrlf=true -c core.eol=crlf`):
* Without the rules, all 47 files differ from the committed bytes after checkout.
* With them, none does. For example, `historical-schemas/v5.json` hashes to the recorded
  `adfdc14bd90a13242abc600403ecdd073d90f08346085fc10658b31e64d21af1`.

**Repairing an existing Windows checkout** made before this change. Git doesn't rewrite files it considers unchanged,
so remove the three folders and check them out again (PowerShell, one line at a time, in the repository folder):

```powershell
git pull
```
```powershell
Remove-Item -Recurse -Force app\src\test\java\com\rahmanilab\lexico, app\src\test\resources\legacy, app\schemas
```
```powershell
git checkout -- app/src/test/java/com/rahmanilab/lexico app/src/test/resources/legacy app/schemas
```
```powershell
git status --short
```
Expected: no output.

Alternatively, create a fresh worktree or clone. This is no longer needed once `.gitattributes` is on main.

## Android SDK location

Gradle finds the SDK through `ANDROID_HOME`, or through `sdk.dir` in `local.properties` at the repository root. That
file is not committed. In `local.properties`, backslashes and the drive colon must be escaped:

```properties
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

Forward slashes also work:

```properties
sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
```

An unescaped `C:\Users\...` is read as `C:Users...` (Java properties treat `\` as an escape character), and Gradle
reports that the SDK location was not found. When `ANDROID_HOME` is set in the shell
(`$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"`), `local.properties` is not needed.
