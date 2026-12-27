<#
.SYNOPSIS
  Yamora B2.4e: the phone's performance verification (release-like benchmark build; uncompiled, Baseline Profile and
  full ahead-of-time compilation), run end to end, with the phone's settings restored and the evidence collected.

.DESCRIPTION
  See PERFORMANCE_VERIFICATION.md. In order:
    1. Read only: one phone attached; Yamora Debug's install times; the four phone settings this script changes.
    2. Builds the verification commit in your existing clone (it checks the clone's remote and that it is clean, then
       checks out the commit, detached) and checks the three APKs (names, not debuggable, the same signing key).
    3. Updates Yamora Debug in place (adb install -r: never uninstalled, cleared or downgraded).
    4. Installs the benchmark app (com.rahmanilab.yamora.benchmark, a separate app with its own data) and its test
       package, and runs every benchmark alone in a fresh process, 3 times in each compilation state.
    5. ALWAYS, also after an error or Ctrl+C: removes the two benchmark packages and restores the four settings.
    6. Checks that Yamora Debug was not reinstalled, writes summary.md and zips the evidence.

  Data safety: the only packages this script ever clears or uninstalls are com.rahmanilab.yamora.benchmark and
  com.rahmanilab.yamora.benchmark.test (every such command goes through Invoke-BenchmarkOnly, which refuses any other
  name). It never runs a Gradle device task and never touches com.rahmanilab.yamora.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\Run-YamoraPerformanceVerification.ps1 -RepoPath "$env:USERPROFILE\Downloads\yamora-b2.4b-acceptance\work\yamora"
#>
[CmdletBinding()]
param(
    # Your existing Yamora clone (its remote must be https://github.com/rahmani-lab/Yamora.git).
    [Parameter(Mandatory = $true)] [string] $RepoPath,
    # The Android SDK (adb, aapt, apksigner) and JDK 17.
    [string] $AndroidHome = "$env:LOCALAPPDATA\Android\Sdk",
    [string] $JavaHome = $env:JAVA_HOME,
    # Where the evidence goes (created; nothing outside it is written except the clone's build output).
    [string] $WorkDir = "$env:USERPROFILE\Downloads\yamora-b2.4e-bp-verification\work",
    # Seconds the phone rests before each run.
    [int] $CooldownSeconds = 60,
    # Runs per benchmark and compilation state.
    [int] $Runs = 3,
    # Skip the in-place update of Yamora Debug (e.g. when rerunning only the benchmarks).
    [switch] $SkipDebugUpdate
)

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
# adb prints UTF-8 (the test figures contain arrows and the less-than-or-equal sign).
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# ------------------------------------------------------------------------------------------------------- constants
$Commit        = 'aacd6bacbd7ad3f42c5ab96b5d37a2d64fdfb7d7'
$Branch        = 'docs/b2.4e-plan'
$YamoraRemote  = 'https://github.com/rahmani-lab/Yamora.git'
$DebugPkg      = 'com.rahmanilab.yamora.debug'
$BenchPkg      = 'com.rahmanilab.yamora.benchmark'
$BenchTestPkg  = 'com.rahmanilab.yamora.benchmark.test'
$Runner        = "$BenchTestPkg/androidx.test.runner.AndroidJUnitRunner"
$Ready         = 'com.rahmanilab.yamora.ui.decks.DecksScreenReadyBenchmark'
$InApp         = 'com.rahmanilab.yamora.ui.decks.DecksInAppNavigationBenchmark'
$Settings      = @('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale', 'stay_on_while_plugged_in')
$States        = @('uncompiled', 'baseline-profile', 'full-aot')

$adb = Join-Path $AndroidHome 'platform-tools\adb.exe'
$bt = Get-ChildItem (Join-Path $AndroidHome 'build-tools') -Directory | Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } | Select-Object -Last 1
$aapt = Join-Path $bt.FullName 'aapt.exe'
$apksigner = Join-Path $bt.FullName 'apksigner.bat'

New-Item -ItemType Directory -Force $WorkDir | Out-Null
$Log = Join-Path $WorkDir 'runner.log'

function Say([string] $text) {
    $line = "{0:HH:mm:ss}  {1}" -f (Get-Date), $text
    Write-Host $line
    Add-Content -Path $Log -Value $line -Encoding UTF8
}
function Stop-Here([string] $why) {
    Say "STOP: $why"
    throw "STOP: $why"
}

# adb, with its output as text lines (stderr included), never an exception on a non-zero exit.
function Adb {
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { $out = & $adb @args 2>&1 | ForEach-Object { "$_" } } finally { $ErrorActionPreference = $old }
    return , @($out)
}
function Shell { return Adb shell @args }

# The only way this script clears or uninstalls anything: the benchmark packages, by exact name, nothing else.
function Invoke-BenchmarkOnly([string] $action, [string] $pkg) {
    if ($pkg -ne $BenchPkg -and $pkg -ne $BenchTestPkg) { throw "refused: '$action' is only ever run on the benchmark packages, not '$pkg'" }
    switch ($action) {
        'clear'     { return Shell pm clear $pkg }
        'uninstall' { return Adb uninstall $pkg }
        default     { throw "refused: unknown action '$action'" }
    }
}

function Installed([string] $pkg) { return [bool](@((Shell pm list packages $pkg) | ForEach-Object { $_.Trim() }) -match "^package:$([regex]::Escape($pkg))$") }
function InstallTimes([string] $pkg) { return (Shell dumpsys package $pkg) | Where-Object { $_ -match 'firstInstallTime|lastUpdateTime' } | ForEach-Object { $_.Trim() } }
function Compiled([string] $pkg) { return ((Shell dumpsys package $pkg) | Select-String -Pattern '\[status=[^\]]*\]' | Select-Object -First 1 | ForEach-Object { $_.Matches[0].Value }) }

$restore = $null
$exitCode = 0

try {
    Say "Yamora B2.4e performance verification, commit $Commit"
    foreach ($tool in @($adb, $aapt, $apksigner)) { if (-not (Test-Path $tool)) { Stop-Here "not found: $tool (check -AndroidHome)" } }
    if (-not $JavaHome -or -not (Test-Path (Join-Path $JavaHome 'bin\java.exe'))) { Stop-Here "JDK 17 not found (set -JavaHome or JAVA_HOME)" }
    $env:JAVA_HOME = $JavaHome

    # ---------------------------------------------------------------------------------------------- 1. read only
    $devices = (Adb devices) | Where-Object { $_ -match "`tdevice$" }
    if (@($devices).Count -ne 1) { Stop-Here "exactly one phone must be attached and authorised (adb devices shows $(@($devices).Count))" }
    Say "Phone: $((Shell getprop ro.product.model) -join '') , Android $((Shell getprop ro.build.version.release) -join '') (API $((Shell getprop ro.build.version.sdk) -join ''))"
    (Shell getprop ro.product.model) + (Shell getprop ro.build.version.sdk) + (Shell getprop ro.build.fingerprint) | Out-File (Join-Path $WorkDir 'phone.txt') -Encoding UTF8

    if (-not (Installed $DebugPkg)) { Stop-Here "$DebugPkg is not installed on this phone" }
    $debugBefore = InstallTimes $DebugPkg
    $debugBefore | Out-File (Join-Path $WorkDir 'debug-before.txt') -Encoding UTF8
    Say "Yamora Debug before: $($debugBefore -join '; ')"
    (Shell pm list packages com.rahmanilab.yamora) | Out-File (Join-Path $WorkDir 'packages-before.txt') -Encoding UTF8

    # Leftovers of an earlier run of this procedure: only ever the benchmark packages.
    foreach ($p in @($BenchTestPkg, $BenchPkg)) {
        if (Installed $p) { Say "Removing a leftover $p from an earlier run"; Invoke-BenchmarkOnly 'uninstall' $p | Out-Null }
    }

    $restore = [ordered]@{}
    foreach ($k in $Settings) { $restore[$k] = ((Shell settings get global $k) -join '').Trim() }
    $restore | ConvertTo-Json | Out-File (Join-Path $WorkDir 'settings-before.json') -Encoding UTF8
    Say "Phone settings recorded (restored at the end): $(($restore.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join ', ')"

    # ------------------------------------------------------------------------------------------ 2. build and check
    Push-Location $RepoPath
    try {
        $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
        $remote = (& git remote get-url origin 2>&1 | Out-String).Trim()
        if ($remote -ne $YamoraRemote) { Stop-Here "the clone's remote is '$remote', not $YamoraRemote" }
        $dirty = (& git status --porcelain 2>&1 | Out-String).Trim()
        if ($dirty) { Stop-Here "the clone has uncommitted changes:`n$dirty" }
        & git fetch -q origin $Branch 2>&1 | ForEach-Object { Say "git: $_" }
        & git checkout -q --detach $Commit 2>&1 | ForEach-Object { Say "git: $_" }
        $head = (& git rev-parse HEAD 2>&1 | Out-String).Trim()
        if ($head -ne $Commit) { $ErrorActionPreference = $old; Stop-Here "the clone is at $head, not $Commit" }
        Say "Building $Commit (assemble only: nothing is installed by Gradle; about 5 minutes)"
        & .\gradlew.bat --no-daemon -q '-Pyamora.testBuildType=benchmark' ':app:assembleDebug' ':app:assembleBenchmark' ':app:assembleBenchmarkAndroidTest' 2>&1 |
            ForEach-Object { Add-Content -Path (Join-Path $WorkDir 'build.log') -Value "$_" }
        $built = $LASTEXITCODE
        $ErrorActionPreference = $old
        if ($built -ne 0) { Stop-Here "the build failed (see build.log)" }
        Copy-Item 'app\build\outputs\apk\debug\app-debug.apk' (Join-Path $WorkDir 'debug.apk') -Force
        Copy-Item 'app\build\outputs\apk\benchmark\app-benchmark.apk' (Join-Path $WorkDir 'benchmark.apk') -Force
        Copy-Item 'app\build\outputs\apk\androidTest\benchmark\app-benchmark-androidTest.apk' (Join-Path $WorkDir 'benchmark-test.apk') -Force
    } finally { Pop-Location }

    function Badging([string] $apk) { $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'; try { return (& $aapt dump badging $apk 2>&1 | ForEach-Object { "$_" }) } finally { $ErrorActionPreference = $old } }
    $b = Badging (Join-Path $WorkDir 'debug.apk')
    if (-not ($b -match "^package: name='$([regex]::Escape($DebugPkg))'")) { Stop-Here "debug.apk is not $DebugPkg" }
    $b = Badging (Join-Path $WorkDir 'benchmark.apk')
    if (-not ($b -match "^package: name='$([regex]::Escape($BenchPkg))'")) { Stop-Here "benchmark.apk is not $BenchPkg" }
    if ($b -match 'application-debuggable') { Stop-Here "benchmark.apk is debuggable; it must not be" }
    $b = Badging (Join-Path $WorkDir 'benchmark-test.apk')
    if (-not ($b -match "^package: name='$([regex]::Escape($BenchTestPkg))'")) { Stop-Here "benchmark-test.apk is not $BenchTestPkg" }
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $zipList = & "$JavaHome\bin\jar.exe" tf (Join-Path $WorkDir 'benchmark.apk') 2>&1 | ForEach-Object { "$_" }
    $ErrorActionPreference = $old
    if (-not ($zipList -contains 'assets/dexopt/baseline.prof')) { Stop-Here "benchmark.apk carries no Baseline Profile" }
    Say "APKs checked: names, benchmark build not debuggable, Baseline Profile packaged"

    function CertOf([string] $apk) { $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'; try { return (& $apksigner verify --print-certs $apk 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -match 'SHA-256 digest' }) } finally { $ErrorActionPreference = $old } }

    # ------------------------------------------------------------------------------- 3. Yamora Debug, in place only
    if (-not $SkipDebugUpdate) {
        $installedPath = ((Shell pm path $DebugPkg) | Where-Object { $_ -match 'base\.apk' } | Select-Object -First 1) -replace '^package:', ''
        Adb pull $installedPath.Trim() (Join-Path $WorkDir 'installed.apk') | Out-Null
        $certInstalled = CertOf (Join-Path $WorkDir 'installed.apk')
        $certNew = CertOf (Join-Path $WorkDir 'debug.apk')
        $certInstalled | Out-File (Join-Path $WorkDir 'cert-installed.txt') -Encoding UTF8
        $certNew | Out-File (Join-Path $WorkDir 'cert-debug.txt') -Encoding UTF8
        if (-not $certInstalled -or (Compare-Object @($certInstalled) @($certNew))) { Stop-Here "debug.apk is not signed with the installed Yamora Debug's key: not updating it" }
        Adb logcat -c | Out-Null
        $r = Adb install -r (Join-Path $WorkDir 'debug.apk')
        Say "Yamora Debug in-place update: $($r -join ' ')"
        if (-not ($r -match '^Success')) { Stop-Here "the in-place update of Yamora Debug did not succeed" }
        $debugAfterUpdate = InstallTimes $DebugPkg
        $debugAfterUpdate | Out-File (Join-Path $WorkDir 'debug-after-update.txt') -Encoding UTF8
        if (($debugBefore | Where-Object { $_ -match 'firstInstallTime' }) -ne ($debugAfterUpdate | Where-Object { $_ -match 'firstInstallTime' })) { Stop-Here "Yamora Debug's firstInstallTime changed" }
        (Adb logcat -d -s YamoraMigration:I) | Out-File (Join-Path $WorkDir 'debug-migration-log.txt') -Encoding UTF8
    } else {
        $debugAfterUpdate = $debugBefore
        $debugAfterUpdate | Out-File (Join-Path $WorkDir 'debug-after-update.txt') -Encoding UTF8
    }

    # ---------------------------------------------------------------------------------------------- 4. benchmarks
    Say "Phone settings for the runs: animations off (the navigation's 700 ms fade is not loading), stay awake while charging"
    foreach ($k in $Settings[0..2]) { Shell settings put global $k 0 | Out-Null }
    Shell settings put global stay_on_while_plugged_in 7 | Out-Null

    foreach ($apk in @('benchmark.apk', 'benchmark-test.apk')) {
        $r = Adb install -t (Join-Path $WorkDir $apk)
        Say "install $apk : $($r -join ' ')"
        if ($r -match [regex]::Escape($DebugPkg)) { Stop-Here "an install message mentions $DebugPkg" }
        if (-not ($r -match '^Success')) { Stop-Here "installing $apk did not succeed" }
    }
    Shell cmd package compile -m speed -f $BenchTestPkg | Out-Null
    Say "Test package (the harness) compiled: $(Compiled $BenchTestPkg)"

    $metricsFile = Join-Path $WorkDir 'perf-metrics.txt'
    function Invoke-BenchmarkRun([string] $state, [string] $name, [int] $n, [string] $cls) {
        Shell am force-stop $BenchPkg | Out-Null
        if ($cls -eq $InApp) { Invoke-BenchmarkOnly 'clear' $BenchPkg | Out-Null } # the benchmark app's own data only
        Start-Sleep -Seconds $CooldownSeconds
        $temp = ((Shell dumpsys battery) | Where-Object { $_ -match 'temperature|level' }) -join ' '
        Adb logcat -c | Out-Null
        $label = "$state-$name-$n"
        $out = Shell am instrument -w -e class $cls $Runner
        $out | Out-File (Join-Path $WorkDir "perf-$label.txt") -Encoding UTF8
        $result = ($out | Where-Object { $_ -match '^(OK|FAILURES)' } | Select-Object -First 1)
        if (-not $result) { $result = 'NO RESULT' }
        Say ("{0,-34} {1}   (app {2}; {3})" -f $label, $result, (Compiled $BenchPkg), $temp.Trim())
        $lines = (Adb logcat -d -v time -s YamoraTestMetrics:I) | Where-Object { $_ -match 'YamoraTestMetrics' }
        Add-Content -Path $metricsFile -Value "=== $label | $result | $(Compiled $BenchPkg) | $($temp.Trim())" -Encoding UTF8
        Add-Content -Path $metricsFile -Value $lines -Encoding UTF8
    }

    foreach ($state in $States) {
        Shell am force-stop $BenchPkg | Out-Null
        switch ($state) {
            'uncompiled' { Shell cmd package compile -m verify -f $BenchPkg | Out-Null }
            'baseline-profile' {
                # As AndroidX Macrobenchmark does: ProfileInstaller writes the APK's Baseline Profile, Android compiles it.
                Invoke-BenchmarkOnly 'clear' $BenchPkg | Out-Null
                $r = Shell am broadcast -f 32 -a androidx.profileinstaller.action.INSTALL_PROFILE -n "$BenchPkg/androidx.profileinstaller.ProfileInstallReceiver"
                Say "ProfileInstaller: $($r -join ' ')"
                $r | Out-File (Join-Path $WorkDir 'profile-install.txt') -Encoding UTF8
                if (-not ($r -match 'result=1')) { Say "WARNING: ProfileInstaller did not report result=1 (installed); the baseline-profile figures may not be what they claim" }
                Start-Sleep -Seconds 2
                Shell am force-stop $BenchPkg | Out-Null
                Shell cmd package compile -m speed-profile -f $BenchPkg | Out-Null
            }
            'full-aot' { Shell cmd package compile -m speed -f $BenchPkg | Out-Null }
        }
        Say "== ${state}: app $(Compiled $BenchPkg)"
        for ($n = 1; $n -le $Runs; $n++) {
            Invoke-BenchmarkRun $state 'list' $n "$Ready#fiveThousandDecks"
            Invoke-BenchmarkRun $state 'focus' $n "$Ready#fiveThousandDecksFocusedView"
            Invoke-BenchmarkRun $state 'inapp' $n $InApp
        }
    }
} catch {
    $exitCode = 1
    Say "ERROR: $($_.Exception.Message)"
} finally {
    # ---------------------------------------------------------------- 5. always: remove the benchmark app, restore
    try {
        foreach ($p in @($BenchTestPkg, $BenchPkg)) {
            if (Installed $p) { Say "uninstall $p : $((Invoke-BenchmarkOnly 'uninstall' $p) -join ' ')" }
        }
    } catch { Say "WARNING: could not remove the benchmark packages: $($_.Exception.Message). Remove them by hand: adb uninstall $BenchTestPkg, then adb uninstall $BenchPkg" }
    if ($restore) {
        foreach ($k in $restore.Keys) {
            $v = $restore[$k]
            if ($v -eq 'null' -or $v -eq '') { Shell settings delete global $k | Out-Null } else { Shell settings put global $k $v | Out-Null }
        }
        $now = [ordered]@{}; foreach ($k in $Settings) { $now[$k] = ((Shell settings get global $k) -join '').Trim() }
        $now | ConvertTo-Json | Out-File (Join-Path $WorkDir 'settings-after.json') -Encoding UTF8
        $same = @($Settings | Where-Object { $now[$_] -ne $restore[$_] -and -not (($restore[$_] -eq '' -or $restore[$_] -eq 'null') -and $now[$_] -eq 'null') }).Count -eq 0
        Say ("Phone settings restored: {0} ({1})" -f $(if ($same) { 'yes' } else { 'CHECK BY HAND' }), (($now.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join ', '))
    }
}

# --------------------------------------------------------------------------------------- 6. checks and evidence
try {
    (Shell pm list packages com.rahmanilab.yamora) | Out-File (Join-Path $WorkDir 'packages-after.txt') -Encoding UTF8
    $debugAfter = InstallTimes $DebugPkg
    $debugAfter | Out-File (Join-Path $WorkDir 'debug-after-perf.txt') -Encoding UTF8
    $debugOk = (Installed $DebugPkg) -and -not (Compare-Object @($debugAfterUpdate) @($debugAfter))
    $benchGone = -not (Installed $BenchPkg) -and -not (Installed $BenchTestPkg)
    Say ("Yamora Debug untouched by the benchmarks: {0}; benchmark packages removed: {1}" -f $debugOk, $benchGone)
    if (-not $debugOk -or -not $benchGone) { $exitCode = 1 }

    # summary.md: per compilation state, the median of the runs (the report recomputes these from perf-metrics.txt).
    $metricsFile = Join-Path $WorkDir 'perf-metrics.txt'
    if (Test-Path $metricsFile) {
        $rows = @(
            @{ n = 'Decks list alone, first run (screen ready)'; p = 'collapsed, 250 rows: screen ready from the emission, first run \(target \S{1,3} 300 ms on API 26\): ([0-9.]+) ms'; f = 'list' },
            @{ n = 'Decks list alone, first run (frame composed)'; p = 'collapsed, 250 rows: frame composed, first run: ([0-9.]+) ms'; f = 'list' },
            @{ n = 'Decks list alone, first run (presentation)'; p = 'collapsed, 250 rows \(250 rows\): presentation, first run: ([0-9.]+) ms'; f = 'list' },
            @{ n = 'Focused view alone, first run (screen ready)'; p = 'focused view, collapsed: screen ready from the emission, first run \(target \S{1,3} 300 ms on API 26\): ([0-9.]+) ms'; f = 'focus' },
            @{ n = 'Focused view alone, first run (frame composed)'; p = 'focused view, collapsed: frame composed, first run: ([0-9.]+) ms'; f = 'focus' },
            @{ n = 'Focused view alone, first run (presentation)'; p = 'focused view, collapsed \(19 rows\): presentation, first run: ([0-9.]+) ms'; f = 'focus' },
            @{ n = 'In-app: Home to Decks list, first opening'; p = 'Home \S{1,3} Decks list, first opening \(target \S{1,3} 300 ms\): ([0-9.]+) ms'; f = 'inapp' },
            @{ n = 'In-app: Decks list to focused view, first opening'; p = 'Decks list \S{1,3} focused view, first opening \(target \S{1,3} 300 ms\): ([0-9.]+) ms'; f = 'inapp' },
            @{ n = 'In-app: Home to Decks list, median of 5 more'; p = 'Home \S{1,3} Decks list, median of 5 more \(target \S{1,3} 300 ms\): ([0-9.]+) ms'; f = 'inapp' },
            @{ n = 'In-app: Decks list to focused view, median of 5 more'; p = 'Decks list \S{1,3} focused view, median of 5 more \(target \S{1,3} 300 ms\): ([0-9.]+) ms'; f = 'inapp' }
        )
        $text = Get-Content $metricsFile -Encoding UTF8
        $blocks = @{}; $cur = $null
        foreach ($l in $text) { if ($l -match '^=== (\S+) \|') { $cur = $Matches[1]; $blocks[$cur] = New-Object System.Collections.ArrayList } elseif ($cur) { [void]$blocks[$cur].Add($l) } }
        $md = New-Object System.Collections.ArrayList
        [void]$md.Add("# B2.4e performance verification: summary`n")
        [void]$md.Add("Commit $Commit. Medians of the runs (each value: run 1 / 2 / 3). Target 300 ms; a run fails beyond 600 ms.`n")
        [void]$md.Add("| Measurement | " + ($States -join ' | ') + ' |')
        [void]$md.Add('|---|' + (($States | ForEach-Object { '---' }) -join '|') + '|')
        foreach ($row in $rows) {
            $cells = foreach ($s in $States) {
                $vals = @()
                for ($n = 1; $n -le $Runs; $n++) {
                    $k = "$s-$($row.f)-$n"
                    if ($blocks.ContainsKey($k)) { $m = $blocks[$k] | Select-String -Pattern $row.p | Select-Object -First 1; if ($m) { $vals += [double]$m.Matches[0].Groups[1].Value } }
                }
                if ($vals.Count -eq 0) { 'n/a' } else { $sorted = $vals | Sort-Object; "**{0:N1}** ({1})" -f $sorted[[int][math]::Floor(($sorted.Count - 1) / 2)], (($vals | ForEach-Object { '{0:N1}' -f $_ }) -join ' / ') }
            }
            [void]$md.Add("| $($row.n) | " + ($cells -join ' | ') + ' |')
        }
        $results = $text | Where-Object { $_ -match '^=== ' }
        [void]$md.Add("`n## Runs`n")
        foreach ($r in $results) { [void]$md.Add("* $($r.Substring(4))") }
        [void]$md.Add("`nYamora Debug untouched by the benchmarks: $debugOk. Benchmark packages removed: $benchGone.")
        $md | Out-File (Join-Path $WorkDir 'summary.md') -Encoding UTF8
        Say "Summary: $(Join-Path $WorkDir 'summary.md')"
    }

    $zip = Join-Path (Split-Path $WorkDir -Parent) 'yamora-b2.4e-bp-evidence.zip'
    if (Test-Path $zip) { Remove-Item $zip -Force }
    $files = Get-ChildItem $WorkDir -File | Where-Object { $_.Extension -ne '.apk' }
    Compress-Archive -Path ($files | ForEach-Object { $_.FullName }) -DestinationPath $zip
    Say "Evidence: $zip (send this file)"
} catch {
    $exitCode = 1
    Say "ERROR while collecting the evidence: $($_.Exception.Message)"
}
exit $exitCode
