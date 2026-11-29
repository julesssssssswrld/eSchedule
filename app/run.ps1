# One-click: make sure a device is ready, build, install and launch eSchedule.
#
#   .\run.ps1               # normal run
#   .\run.ps1 -Sequential   # don't build while the emulator boots (lighter on RAM)
#   .\run.ps1 -Avd Other    # use a different emulator image

param(
    [string]$Avd = "Pixel_8",
    [switch]$Sequential
)

$pkg   = "com.eschedule.app"
$timer = [Diagnostics.Stopwatch]::StartNew()

# ── Helpers ───────────────────────────────────────────────────────────────────

function Stop-WithError {
    param([string]$Message, [int]$Code = 1)
    Write-Host ""
    Write-Host "ERROR: $Message" -ForegroundColor Red
    Pop-Location -ErrorAction SilentlyContinue
    # Opened just for this script (double-click / shortcut)? Keep the window up so the error can be read.
    if ([Environment]::CommandLine -match '\.ps1') { Read-Host "Press Enter to close" | Out-Null }
    exit $Code
}

function Find-Sdk {
    # Same lookup order as the Android tools: env vars, then local.properties, then the default install.
    foreach ($dir in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)) {
        if ($dir -and (Test-Path $dir)) { return $dir }
    }
    $props = Join-Path $PSScriptRoot "local.properties"
    if (Test-Path $props) {
        $line = Get-Content $props | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($line) {
            $dir = ($line -replace '^\s*sdk\.dir\s*=\s*', '') -replace '\\:', ':' -replace '\\\\', '\'
            if (Test-Path $dir) { return $dir }
        }
    }
    return "$env:LOCALAPPDATA\Android\Sdk"
}

function Get-OnlineDevice {
    # Serial of the first fully-online device, or $null. Only lines ending in <TAB>device —
    # never offline/unauthorized.
    & $adb devices 2>$null |
        Select-String "^(emulator-\d+|[A-Za-z0-9:._-]+)`tdevice$" |
        Select-Object -First 1 |
        ForEach-Object { $_.Matches[0].Groups[1].Value }
}

function Test-Booted {
    param([string]$Serial)
    # "$(...)" turns "no output" into "" instead of $null, so .Trim() can't throw mid-boot.
    "$(& $adb -s $Serial shell getprop sys.boot_completed 2>$null)".Trim() -eq "1"
}

function Test-EmulatorDied {
    # emulator.exe may hand off to qemu-system-*; only "dead" when neither is running.
    $script:emuProc -and $script:emuProc.HasExited -and
        -not (Get-Process -Name "qemu-system-*" -ErrorAction SilentlyContinue)
}

function Wait-ForOnline {
    param([int]$TimeoutSec = 180)
    Write-Host "  Waiting for device to come online..." -ForegroundColor Yellow
    $elapsed = 0
    while (-not (Get-OnlineDevice)) {
        if (Test-EmulatorDied) { Stop-WithError "The emulator closed while starting. Try a cold boot from Device Manager." }
        if ($elapsed -ge $TimeoutSec) { Stop-WithError "Device did not come online within ${TimeoutSec}s." }
        Start-Sleep -Seconds 2
        $elapsed += 2
    }
}

function Wait-ForBoot {
    param([string]$Serial, [int]$TimeoutSec = 300)
    if (Test-Booted $Serial) { return }
    Write-Host "  Waiting for Android to finish booting..." -ForegroundColor Yellow
    $elapsed = 0
    while (-not (Test-Booted $Serial)) {
        if (Test-EmulatorDied) { Stop-WithError "The emulator closed while booting." }
        if ($elapsed -ge $TimeoutSec) { Stop-WithError "Boot did not complete within ${TimeoutSec}s." }
        Start-Sleep -Seconds 2
        $elapsed += 2
    }
}

# ── 0. Check the tools before starting anything ──────────────────────────────

# Gradle finds the project from the current folder, so always run from the script's own folder.
Push-Location $PSScriptRoot

$sdk = Find-Sdk
$emu = Join-Path $sdk "emulator\emulator.exe"
$adb = Join-Path $sdk "platform-tools\adb.exe"
$gradle = Join-Path $PSScriptRoot "gradlew.bat"

if (-not (Test-Path $adb)) { Stop-WithError "adb not found at $adb. Install 'Android SDK Platform-Tools' in the SDK Manager." }
& $adb start-server *> $null

# ── 1. Make sure a device is online and booted ───────────────────────────────

$serial   = Get-OnlineDevice
$emuProc  = $null
$buildJob = $null

if ($serial -and (Test-Booted $serial)) {
    Write-Host "Device ready: $serial" -ForegroundColor Green
} else {
    # Waiting on a device: build at the same time unless -Sequential.
    if (-not $Sequential) {
        $buildLog = Join-Path $env:TEMP "eschedule-build.log"
        Write-Host "Building in the background while the device gets ready (log: $buildLog)" -ForegroundColor Cyan
        $buildJob = Start-Process -FilePath $gradle -ArgumentList "assembleDebug", "--console=plain" `
            -WorkingDirectory $PSScriptRoot -NoNewWindow -PassThru `
            -RedirectStandardOutput $buildLog -RedirectStandardError "$buildLog.err"
        $null = $buildJob.Handle   # cache the handle so ExitCode is readable later
    }

    if (-not $serial) {
        $emuLine = & $adb devices 2>$null | Select-String "emulator-"
        if (-not $emuLine) {
            if (-not (Test-Path $emu)) { Stop-WithError "Emulator not found at $emu, and no device is connected." }
            if (-not ((& $emu -list-avds 2>$null) -contains $Avd)) {
                Stop-WithError "No emulator named '$Avd'. Available: $((& $emu -list-avds 2>$null) -join ', ')"
            }
            Write-Host "Starting emulator ($Avd)..." -ForegroundColor Cyan
            $emuProc = Start-Process $emu -ArgumentList "-avd", $Avd, "-no-boot-anim" -PassThru
        } else {
            Write-Host "Emulator detected (offline/booting), waiting..." -ForegroundColor Yellow
        }
        Wait-ForOnline
        $serial = Get-OnlineDevice
    }

    Wait-ForBoot -Serial $serial
    Write-Host "Device ready: $serial" -ForegroundColor Green
}

# ── 2. Build & install ────────────────────────────────────────────────────────

if ($buildJob) {
    if (-not $buildJob.HasExited) { Write-Host "Waiting for the background build to finish..." -ForegroundColor Yellow }
    $buildJob.WaitForExit()
    if ($buildJob.ExitCode -ne 0) {
        Get-Content $buildLog, "$buildLog.err" -Tail 30 -ErrorAction SilentlyContinue | Write-Host
        Stop-WithError "Build failed (exit $($buildJob.ExitCode)). Full log: $buildLog" $buildJob.ExitCode
    }
}

Write-Host ""
Write-Host "Installing on $serial..." -ForegroundColor Cyan
# Only the chosen device, even when a phone and the emulator are both connected.
$env:ANDROID_SERIAL = $serial
& $gradle installDebug
if ($LASTEXITCODE -ne 0) {
    Write-Host ""
    Write-Host "If the error mentions INSTALL_FAILED_UPDATE_INCOMPATIBLE, a copy signed with a different key" -ForegroundColor Yellow
    Write-Host "(e.g. an APK from GitHub) is installed. Remove it first - this wipes the app's data:" -ForegroundColor Yellow
    Write-Host "  & `"$adb`" -s $serial uninstall $pkg" -ForegroundColor Yellow
    Stop-WithError "Build/install failed (exit $LASTEXITCODE)." $LASTEXITCODE
}

# ── 3. Launch ─────────────────────────────────────────────────────────────────

Write-Host "Launching $pkg..." -ForegroundColor Cyan
& $adb -s $serial shell monkey -p $pkg -c android.intent.category.LAUNCHER 1 | Out-Null

Pop-Location
Write-Host ("Done in {0:N0}s." -f $timer.Elapsed.TotalSeconds) -ForegroundColor Green
