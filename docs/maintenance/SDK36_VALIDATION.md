# Android SDK 36 migration: verification report and validation guide

Status: verification of the Option A migration (PR "build: target Android 16 (SDK 36) with AGP 8.13.2 and Gradle 8.13").
Plan: `ANDROID_SDK_MIGRATION_PLAN.md`. This document reports what the automated CI verification **actually showed** and
what it did **not** show. The automated CI verification did not run the app. **The maintainer then validated the app on a
physical device and on a 16 KB-page emulator; the reported results are recorded in section 8.** The guide and checklist
in sections 6 and 7 are kept for repeat validation.

## 1. What changed

| Item | Before | After |
|---|---|---|
| compileSdk / targetSdk | 34 / 34 | **36 / 36** |
| minSdk | 26 | 26 (unchanged) |
| Android Gradle Plugin | 8.6.1 | **8.13.2** (latest stable 8.13 patch; Google Maven lists 8.13.0, 8.13.1, 8.13.2) |
| Gradle wrapper | 8.9 | **8.13** (only `distributionUrl`; the wrapper jar is byte-identical) |
| CI / code JDK | 17 | 17 (unchanged) |
| Manifest | `tools:targetApi="34"` | pin and unused `tools` namespace removed; `android:enableOnBackInvokedCallback="true"` set explicitly (the default at target 36) |
| Kotlin, KSP, Compose, Room, DataStore, Coroutines, all app dependencies | | unchanged |

Application ID, namespace, Room schema, storage contracts, backup rules, localization, palettes and learning
algorithms are untouched. Edge-to-edge needed no code change: `MainActivity` already calls `enableEdgeToEdge()`.

## 2. Verification performed (GitHub Actions, ubuntu runner, JDK 17, SDK platform 36, Build Tools 36.0.0)

| Check | Result |
|---|---|
| Debug build (`assembleDebug`) | pass |
| Full unit-test suite (`testDebugUnitTest`) | pass |
| Android lint (`lintDebug`) | pass |
| Release APK (`assembleRelease`, R8 and resource shrinking on) | pass |
| Release AAB (`bundleRelease`) | pass |
| Release signed through AGP with a **disposable** test key (generated inside the job, deleted afterwards; no production key or secret) | pass |
| `apksigner verify --print-certs` on the signed APK | "Verifies"; APK Signature Scheme v2; 1 signer, the disposable certificate |
| `jarsigner -verify` on the signed AAB | "jar verified" |
| `zipalign -c -P 16 -v 4` on the release APK | "Verification successful"; every `.so` is stored uncompressed on a 16 KB boundary |
| AAB bundle config (bundletool 1.18.3) | `uncompressNativeLibraries` alignment `PAGE_ALIGNMENT_16K` |
| ELF PT_LOAD alignment of all native libraries, APK and AAB | see section 3 |
| Release APK dependency inspection (minified dex) | 0 classes from Netty, Bouncy Castle, Guava, protobuf-java, commons, jdom, jose4j or the Kotlin Gradle plugin |
| AAB dependency inspection (AGP library metadata) | no alerted library; the only Guava-group entry is `com.google.guava:listenablefuture` (a stub, no alert) |

## 3. Native libraries and 16 KB alignment

The release APK and AAB contain three native libraries for each of four ABIs. ELF `PT_LOAD` segment alignment:

| Library | arm64-v8a | x86_64 | armeabi-v7a | x86 |
|---|---|---|---|---|
| `libandroidx.graphics.path.so` | 16 KB (0x4000) | 16 KB | 16 KB | 16 KB |
| `libdatastore_shared_counter.so` | 16 KB | 16 KB | 16 KB | 16 KB |
| `libtranslate_jni.so` (ML Kit Translate 17.0.3) | 16 KB | 16 KB | **4 KB (0x1000)** | **4 KB (0x1000)** |

- **All 64-bit libraries (arm64-v8a, x86_64) are 16 KB aligned.** Only the 32-bit ML Kit libraries (`armeabi-v7a`, `x86`)
  are 4 KB aligned.
- **Maintainer decision:** Android's documentation states the 16 KB requirement for 64-bit devices (arm64-v8a and
  x86_64), so the existing 32-bit ABI support and the ML Kit Translate version are **preserved**; no ABI is removed and
  ML Kit is not upgraded because of the 4 KB alignment of its 32-bit libraries. A Play Console pre-launch report has not
  been run (not part of this PR).

## 4. Dependency trees before and after

"Before" is `main` (AGP 8.6.1, Gradle 8.9); "after" is this branch (AGP 8.13.2, Gradle 8.13). Trees were resolved with
`buildEnvironment` and `:app:dependencies` in CI.

- **Application classpaths are identical.** `release`/`debug` `RuntimeClasspath` (154 / 161 resolved artifacts) and
  `CompileClasspath` (136 / 141), the unit-test and androidTest classpaths: same artifacts, same versions.
- **Build tooling differs, as expected:** the build-script classpath (AGP and its libraries) and the AGP-managed
  `_internal-unified-test-platform-*` configurations changed (106 tooling artifacts resolve to a different version;
  12 appear that were not there before: `gradle-common-api`, `android-device-provider-profile(-proto)`,
  `auto-service(-annotations)`, `protobuf-kotlin`, `grpc-inprocess`, `grpc-services`, `grpc-util`,
  `opencensus-api`, `opencensus-proto`, `atomicfu-jvm`; 4 disappear).
- The Kotlin plugin, KSP and the Room compiler are unchanged.

## 5. Effect on the 63 open Dependabot alerts (nothing dismissed)

| | Count |
|---|---|
| Expected to be **resolved** by this migration | **7** (commons-io 2.13.0 to 2.16.1: 1 high; Bouncy Castle 1.77 to 1.79: 6 medium) |
| **Remain** | **56**: all 3 critical, 23 of the 24 high, 27 medium, 3 low |
| New alerts expected from the **12 new** tooling artifacts | unknown until the dependency graph is resubmitted after merge and GitHub reassesses |

Versions after the migration for the alerted families: Netty 4.1.110.Final (and 4.1.93.Final in the UTP core),
Bouncy Castle 1.79, Guava 31.1-jre / 32.0.1-jre / 33.3.1-jre, protobuf-java 3.24.4 / 3.25.5, commons-io 2.16.1,
commons-compress 1.21, jose4j 0.9.5, jdom2 2.0.6, Kotlin Gradle plugin 2.0.21. The alerts are build and test tooling only
(see `SECURITY_ASSESSMENT.md`); constraints for them are a separate PR after this one is merged and the graph is
resubmitted. This PR contains no dependency override.

## What this verification did not show

- No installation or run on a device or emulator, including a 16 KB-page emulator.
- No exercise of Android 15/16 behaviour (insets, predictive back, notifications, backup/restore, background work).
- No Play Console pre-launch report; no real (production) signing.
- No instrumented or managed-device tests (the project has none), so the Unified Test Platform was only resolved.

## 6. Windows PowerShell validation guide

Run these on your Windows development laptop from the repository root. **These scripts were written and reviewed but not executed on Windows by the automation** (no PowerShell was available); the ELF offsets in `Get-ElfLoadAlign` were checked against `readelf` on a Linux binary. If a command misbehaves, report it rather than trusting a wrong result. They assume Android SDK Platform 36 and Build
Tools 36.0.0 are installed (as you reported) and JDK 17 is the active Java. Nothing below needs the production signing
key; **never use it for these checks**.

### 6.1 Set-up and toolchain check

```powershell
# Use your own clone of rahmani-lab/Yamora; the remote is usually called "origin".
git fetch origin
git checkout chore/sdk-36-option-a

# Android SDK location (adjust if you installed it elsewhere).
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt  = "$sdk\build-tools\36.0.0"
Test-Path "$sdk\platforms\android-36", $bt         # both must print True

java -version                                       # expect a 17.x runtime
.\gradlew.bat --version                             # expect: Gradle 8.13, "JVM: 17..."
```

### 6.2 Debug build, full unit tests, lint

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-build-cache --continue
# Reports: app\build\reports\tests\testDebugUnitTest\index.html and app\build\reports\lint-results-debug.html
```

### 6.3 Release APK and AAB (unsigned)

```powershell
.\gradlew.bat :app:assembleRelease :app:bundleRelease --no-build-cache
Get-ChildItem app\build\outputs\apk\release, app\build\outputs\bundle\release
```

### 6.4 16 KB checks (zip alignment and ELF segment alignment)

```powershell
$apk = (Get-ChildItem app\build\outputs\apk\release\*.apk | Select-Object -First 1).FullName

# 1) Zip alignment for 16 KB pages (uncompressed native libraries must start on 16 KB boundaries).
& "$bt\zipalign.exe" -c -P 16 -v 4 $apk | Select-String "\.so|Verification"

# 2) ELF PT_LOAD alignment of every native library, in the APK and in the AAB. Pure PowerShell, no extra tools.
function Get-ElfLoadAlign([byte[]]$b) {
  if ($b[0] -ne 0x7F -or $b[1] -ne 0x45) { return $null }
  $is64 = $b[4] -eq 2
  if ($is64) { $phoff = [BitConverter]::ToInt64($b,0x20); $phsz = [BitConverter]::ToUInt16($b,0x36); $phn = [BitConverter]::ToUInt16($b,0x38) }
  else       { $phoff = [BitConverter]::ToUInt32($b,0x1C); $phsz = [BitConverter]::ToUInt16($b,0x2A); $phn = [BitConverter]::ToUInt16($b,0x2C) }
  $out = @()
  for ($i = 0; $i -lt $phn; $i++) {
    $o = [int]($phoff + $i * $phsz)
    if ([BitConverter]::ToUInt32($b,$o) -eq 1) {                       # PT_LOAD
      $out += if ($is64) { [BitConverter]::ToUInt64($b,$o+0x30) } else { [BitConverter]::ToUInt32($b,$o+0x1C) }
    }
  }
  $out | Sort-Object -Unique
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$aab = (Get-ChildItem app\build\outputs\bundle\release\*.aab | Select-Object -First 1).FullName
foreach ($file in @($apk, $aab)) {
  $zip = [IO.Compression.ZipFile]::OpenRead($file)
  foreach ($e in $zip.Entries | Where-Object { $_.FullName -like "*.so" }) {
    $ms = New-Object IO.MemoryStream; $s = $e.Open(); $s.CopyTo($ms); $s.Dispose()
    $al = Get-ElfLoadAlign $ms.ToArray()
    $ok = if (($al | Where-Object { $_ -lt 16384 }).Count -eq 0) { "OK  " } else { "FAIL" }
    "{0} {1}  {2}  align={3}" -f $ok, (Split-Path $file -Leaf), $e.FullName, ($al -join ",")
  }
  $zip.Dispose()
}
# Every line must say OK (all PT_LOAD alignments >= 16384).
```

### 6.5 Disposable-key signing and verification (never the production key)

```powershell
$ks = Join-Path $env:TEMP "yamora-disposable-test.jks"
$pw = -join ((48..57 + 97..122) | Get-Random -Count 20 | ForEach-Object { [char]$_ })   # throwaway password
Remove-Item $ks -ErrorAction SilentlyContinue
keytool -genkeypair -keystore $ks -storepass $pw -keypass $pw -alias disposable `
        -keyalg RSA -keysize 3072 -validity 2 -dname "CN=Disposable Test Key, O=none"

.\gradlew.bat :app:assembleRelease :app:bundleRelease --no-build-cache `
  "-Pandroid.injected.signing.store.file=$ks" "-Pandroid.injected.signing.store.password=$pw" `
  "-Pandroid.injected.signing.key.alias=disposable" "-Pandroid.injected.signing.key.password=$pw"

$apk = (Get-ChildItem app\build\outputs\apk\release\*.apk | Select-Object -First 1).FullName
& "$bt\apksigner.bat" verify --verbose --print-certs $apk      # expect "Verifies" and the disposable certificate
$aab = (Get-ChildItem app\build\outputs\bundle\release\*.aab | Select-Object -First 1).FullName
jarsigner -verify -certs $aab                                  # expect "jar verified"

Remove-Item $ks                                                # delete the disposable key afterwards
Remove-Variable pw
```

### 6.6 Optional: 16 KB emulator and install smoke test

1. Android Studio -> Device Manager -> create a device with an **Android 16 (API 36) 16 KB page size** system image
   (listed as "Google APIs ... 16 KB Page Size" in the SDK Manager).
2. `adb shell getconf PAGE_SIZE` must print `16384`.
3. `adb install -r $apk` (the disposable-key release APK) and launch the app. It must start without the
   "app is not 16 KB compatible" dialog.

### 6.7 Resolved dependency trees (to compare with the CI evidence)

```powershell
.\gradlew.bat buildEnvironment > buildenv-after.txt
.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath > release-runtime-after.txt
```

## 7. Manual device-testing checklist

The automated verification ran none of this checklist. The maintainer's reported device validation is in section 8, which does not itemise the checklist rows; use the table for repeat validation.

Devices: an Android 16 phone (target-36 behaviour); an older phone on Android 8 or 9 (minSdk 26); an Android 13 or 14
device (permission model); a tablet or tablet emulator (>= 600 dp); a 16 KB-page emulator image. Run light and dark
themes, English and one right-to-left language (Persian or Arabic), gesture and 3-button navigation.

| # | Area | Check |
|---|---|---|
| 1 | First launch / splash | Install over an existing install (upgrade) and fresh. Splash then the app, no blank flash or crash. |
| 2 | Edge-to-edge / insets | Every main screen: content not hidden under the status bar, navigation bar or gesture bar; bottom bars and sheets clear the navigation bar; app bars not clipped. |
| 3 | Keyboard | Open the keyboard on the edit-card, lookup, settings (AI key) and search fields: the focused field stays visible. (`windowSoftInputMode=adjustResize` with edge-to-edge relies on Compose insets; no `imePadding()` is used today, so look closely.) |
| 4 | Predictive back | Back gesture from every screen, bottom sheet and dialog; from the root it exits; unsaved-edit flows (edit card, import/export) still confirm or keep state. Opt-in is explicit (`enableOnBackInvokedCallback`). |
| 5 | Notifications | Notification permission grant / deny / "don't ask again"; reminder fires at the chosen time; still fires after reboot, app update and force-stop. |
| 6 | Background work | Leave the reminder enabled for 2-3 days across standby buckets; no missed or duplicated reminders. |
| 7 | Quick Word Lookup | Select text in another app, "Yamora" action opens the lookup sheet over the host app, save to deck, dismiss returns to the host app. Check its translucent window and navigation-bar area. |
| 8 | Backup / restore | Selective export and import round trip; full export/import; Android cloud backup and device-to-device restore keep the database and settings (rules unchanged). |
| 9 | Data integrity | Existing decks, cards and review history intact after upgrade; learning schedules unchanged. |
| 10 | Localization | All 10 locales open; RTL layouts mirror correctly; locale switch persists. |
| 11 | Palettes | Indigo Slate (default) and the other palettes and surface modes render correctly in light, dark and AMOLED. |
| 12 | Large screens | Rotate and resize (split-screen / freeform) on a tablet: layouts reflow, no clipped content. |
| 13 | Images and files | Pick an image for a card (photo picker); create and open documents through the system picker. |
| 14 | Release build | Repeat the smoke test on the signed release build (R8 enabled) to catch shrinker-related crashes. |

## 8. Device validation results (reported by the maintainer, 4 December 2026)

Validated on the SDK 36 branch (PR head `807e8a4e189b2eada4090b456d27728191befedc`):

| Device | Android | Page size | Result |
|---|---|---|---|
| Physical Samsung Galaxy A73 5G | API 36 | 4096 bytes | Installed and tested successfully |
| Android Emulator, x86_64 | API 36 | **16384 bytes** (16 KB) | Installed and tested successfully |

Reported outcome on both: the application launches, the core functionality works, and ML Kit translation works, without
relying on the page-size compatibility mode. The 16 KB emulator run is the actual runtime validation that the 64-bit
(x86_64) native libraries load with 16 KB pages.

Recorded as reported, not independently re-run by the automation. Not covered by this report: individual checklist rows
of section 7, an arm64-v8a device with 16 KB pages, a Play Console pre-launch report, and production signing.
