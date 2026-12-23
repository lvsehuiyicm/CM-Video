# One host APK; each external plugin has its own directory and ABI package.
param(
    [string]$JavaHome = "",
    [string]$PythonExe = "",
    [string]$VerifierPython = "python",
    [switch]$LocalBaseline,
    [switch]$NoBuild
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
if (-not (Test-Path -LiteralPath (Join-Path $root "keystore.properties"))) {
    throw "Official release signing configuration is required."
}
if (-not $JavaHome) {
    $jdkCandidates = @(
        $env:JAVA_HOME,
        (Get-ChildItem -Path (Join-Path $env:USERPROFILE ".jdks") -Directory -ErrorAction SilentlyContinue |
            Where-Object Name -Match '(^|[-_])21\.0\.13([+._-]|$)' | Sort-Object Name -Descending | Select-Object -ExpandProperty FullName),
        (Get-ChildItem -Path "C:\Program Files\Eclipse Adoptium" -Directory -ErrorAction SilentlyContinue |
            Where-Object Name -Match '^jdk-21\.0\.13' | Sort-Object Name -Descending | Select-Object -ExpandProperty FullName)
    )
    foreach ($candidate in $jdkCandidates) {
        if ($candidate -and (Test-Path -LiteralPath (Join-Path $candidate "bin\java.exe"))) {
            $JavaHome = $candidate
            break
        }
    }
}
if (-not $JavaHome) { throw "Temurin JDK 21.0.13+9 is required. Install it or specify -JavaHome." }
$javaVersion = (& (Join-Path $JavaHome "bin\java.exe") -version 2>&1 | Select-Object -First 1).ToString()
if ($javaVersion -notmatch 'version "21\.0\.13(?:\+|"|\s)') {
    throw "Release builds require Temurin-compatible Java 21.0.13 to match GitHub Actions. Found: $javaVersion"
}
if (-not $PythonExe) {
    $candidate = Join-Path $env:LOCALAPPDATA "Programs\Python\Python310\python.exe"
    if (Test-Path -LiteralPath $candidate) { $PythonExe = $candidate }
}
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$buildTools = Get-ChildItem -LiteralPath (Join-Path $sdk "build-tools") -Directory |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $buildTools) { throw "Android SDK build tools are required." }

$timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
$dist = Join-Path $root "dist"
$stage = Join-Path $root "build\mobile-release-stage-$timestamp"
$published = Join-Path $root "build\mobile-release-published-$timestamp"
$versionFile = Join-Path $dist "versions.json"
if (-not (Test-Path -LiteralPath $versionFile)) { $versionFile = Join-Path $root "tools\plugin-api\versions.json" }
$environment = @{
    JAVA_HOME = $JavaHome
    ANDROID_HOME = $sdk
    ANDROID_BUILD_TOOLS = $buildTools.Name
    # Windows 的 zipfile 不接受 1980 年之前的时间戳，pip 生成启动脚本时会踩到
    SOURCE_DATE_EPOCH = if ($IsWindows) { "315532800" } else { "0" }
    PYTHONHASHSEED = "0"
    RELEASE_FLAVOR = "universal"
    RELEASE_TAG = "stage-$timestamp"
    RELEASE_OUTPUT_DIR = $stage
    GITHUB_STEP_SUMMARY = (Join-Path $root "build\mobile-package-summary.md")
}
$previous = @{}
foreach ($key in $environment.Keys) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, "Process")
    [Environment]::SetEnvironmentVariable($key, $environment[$key], "Process")
}
Push-Location $root
try {
    New-Item -ItemType Directory -Path (Join-Path $root "build") -Force | Out-Null
    function Clear-MobileStage {
        if (-not (Test-Path -LiteralPath $stage)) { return }
        $buildRoot = (Resolve-Path (Join-Path $root "build")).Path.TrimEnd('\') + '\'
        $resolvedStage = (Resolve-Path -LiteralPath $stage).Path
        if (-not $resolvedStage.StartsWith($buildRoot, [StringComparison]::OrdinalIgnoreCase) -or
            $resolvedStage -ne [System.IO.Path]::GetFullPath($stage)) {
            throw "Refusing to clear a stage outside this build directory: $resolvedStage"
        }
        Remove-Item -LiteralPath $resolvedStage -Recurse -Force
    }
    function Copy-LocalBaselinePlugins($baseline, [string]$baselineDirectory, [string]$destination) {
        # Offline mode uses only the exact versions named by the local state.
        # Never substitute a freshly rebuilt package for an unavailable old one.
        foreach ($entry in $baseline.plugins.PSObject.Properties) {
            if ($entry.Name -notmatch '^([a-z][a-z0-9]{0,39})/(arm64-v8a|armeabi-v7a)$' -or
                $entry.Value.version -notmatch '^\d+\.\d+\.\d+$') {
                throw "Invalid component identity or version in the local baseline: $($entry.Name)"
            }
            $identity, $abi = $entry.Name.Split('/')
            $filename = "$identity-$abi-v$($entry.Value.version).koreplugin"
            $source = Join-Path $baselineDirectory "plugins\$identity\$abi\$filename"
            if (-not (Test-Path -LiteralPath $source -PathType Leaf)) {
                throw "-LocalBaseline cannot safely reuse the missing published package: $source. Run once without -LocalBaseline to restore the official inventory, or restore this exact local package. No download was attempted."
            }
            Copy-Item -LiteralPath $source -Destination (Join-Path $destination $filename)
        }
    }
    & $VerifierPython (Join-Path $PSScriptRoot "ci\update-plugin-resource-ids.py")
    if ($LASTEXITCODE -ne 0) { throw "Plugin resource compatibility check failed: $LASTEXITCODE" }
    $previous["GITHUB_SHA"] = $env:GITHUB_SHA
    $env:GITHUB_SHA = (& git rev-parse HEAD).Trim()
    if ($LASTEXITCODE -ne 0) { throw "Cannot read source revision." }

    New-Item -ItemType Directory -Path $published -ErrorAction Stop | Out-Null
    $baselineDirectory = Join-Path $dist "baseline"
    $baselineState = Join-Path $baselineDirectory "state.json"
    if ($LocalBaseline) {
        $previous["GIT_NO_LAZY_FETCH"] = $env:GIT_NO_LAZY_FETCH
        $env:GIT_NO_LAZY_FETCH = "1"
        if (Test-Path -LiteralPath $baselineState) {
            $restored = Get-Content -LiteralPath $baselineState -Raw | ConvertFrom-Json
            Copy-LocalBaselinePlugins $restored $baselineDirectory $published
            $inputScheme = (& $VerifierPython -c "import runpy; print(runpy.run_path('tools/ci/plugin-inputs.py')['INPUT_SCHEME'])").Trim()
            if ($LASTEXITCODE -ne 0) { throw "Cannot inspect the plugin input comparison scheme." }
            if ($restored.sourceFingerprintScheme -ne $inputScheme) {
                if (-not $restored.sourceCommit) {
                    throw "-LocalBaseline needs the published source revision or recorded player input fingerprints. Restore the official baseline once without -LocalBaseline; no download was attempted."
                }
                & $VerifierPython (Join-Path $PSScriptRoot "ci\plugin-inputs.py") --root $root --ref $restored.sourceCommit --output (Join-Path $published "source-inputs.json")
                if ($LASTEXITCODE -ne 0) { throw "-LocalBaseline cannot read the published source from the local Git object store. Fetch that revision before using offline mode; no automatic download was attempted." }
            }
        } else {
            Write-Host "No local component baseline exists; initializing the first local release."
            & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") initialize-state --root $root --dist $dist
            if ($LASTEXITCODE -ne 0) { throw "Cannot initialize the local release baseline." }
        }
    } else {
        $previous["GH_TOKEN"] = $env:GH_TOKEN
        if (-not $env:GH_TOKEN) {
            if ($env:GITHUB_TOKEN) { $env:GH_TOKEN = $env:GITHUB_TOKEN }
            else {
                if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
                    throw "Set GH_TOKEN or install and authenticate GitHub CLI to restore the official baseline. Use -LocalBaseline for an existing offline inventory."
                }
                $releaseToken = @(& gh auth token --hostname github.com)
                if ($LASTEXITCODE -ne 0 -or -not $releaseToken) { throw "Cannot obtain GitHub authentication for the release baseline." }
                $env:GH_TOKEN = ($releaseToken -join "").Trim()
                $releaseToken = $null
            }
        }
        $restoreOutput = @(& $VerifierPython (Join-Path $PSScriptRoot "ci\restore-release-baseline.py") --root $root --dist $dist --published $published --repo ingriddaleusag-dotcom/Koreplay)
        if ($LASTEXITCODE -ne 0) { throw "Cannot restore the official component baseline and its exact published packages." }
        $restoreOutput | ForEach-Object { Write-Host $_ }
        $restoreResult = $restoreOutput[-1] | ConvertFrom-Json
        if ($restoreResult.baseline_source_commit) {
            & git cat-file -e "$($restoreResult.baseline_source_commit)^{commit}" 2>$null
            if ($LASTEXITCODE -ne 0) {
                & git fetch --no-tags origin $restoreResult.baseline_source_commit
                if ($LASTEXITCODE -ne 0) { throw "Cannot fetch the source revision of the published baseline." }
            }
        }
    }

    if (Test-Path -LiteralPath $baselineState) {
        $restored = Get-Content -LiteralPath $baselineState -Raw | ConvertFrom-Json
        # A content-v1 baseline may still refer to an older signed manifest
        # without contentSha256. Its digest report is needed for safe reuse too.
        $needsContentDigests = $restored.fingerprintScheme -ne "content-v1"
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        foreach ($package in Get-ChildItem -LiteralPath $published -Filter '*.koreplugin' -File) {
            $archive = [System.IO.Compression.ZipFile]::OpenRead($package.FullName)
            try {
                $manifestEntry = $archive.GetEntry("plugin.json")
                if (-not $manifestEntry) { throw "Published package has no plugin manifest: $($package.Name)" }
                $reader = [System.IO.StreamReader]::new($manifestEntry.Open())
                try { $manifest = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
                if (-not $manifest.contentSha256) { $needsContentDigests = $true }
            } finally { $archive.Dispose() }
        }
        if ($needsContentDigests) {
            $digests = Join-Path $published "content-digests.json"
            $digestArgs = @(':app-mobile:pluginContentDigests', '--console=plain', "-PpluginDir=$published", "-PdigestOutput=$digests")
            & (Join-Path $root "gradlew.bat") @digestArgs
            if ($LASTEXITCODE -ne 0) { throw "Cannot compute the exact published plugin content digests." }
            & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") migrate-fingerprints --root $root --dist $dist --digests $digests --published $published
            if ($LASTEXITCODE -ne 0) { throw "Cannot migrate the release baseline." }
        }
        $restored = Get-Content -LiteralPath $baselineState -Raw | ConvertFrom-Json
        if ($restored.hostFingerprintScheme -ne "host-content-v1") {
            $hostAsset = "Koreplay-mobile-universal-v$($restored.hostVersion).apk"
            $hostPath = Join-Path $baselineDirectory $hostAsset
            if (-not (Test-Path -LiteralPath $hostPath)) {
                if ($LocalBaseline) { throw "-LocalBaseline requires the exact cached host APK for migration: $hostPath. No download was attempted." }
                if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "GitHub CLI is required for this legacy host fingerprint migration." }
                $releaseTags = & gh release list --repo ingriddaleusag-dotcom/Koreplay --limit 100 --json tagName --jq '.[].tagName'
                if ($LASTEXITCODE -ne 0) { throw "Cannot locate the published host APK for migration." }
                $hostTag = ""
                foreach ($candidateTag in $releaseTags) {
                    $names = @(& gh release view $candidateTag --repo ingriddaleusag-dotcom/Koreplay --json assets --jq '.assets[].name')
                    if ($LASTEXITCODE -ne 0) { throw "Cannot inspect release assets for $candidateTag." }
                    if ($names -contains $hostAsset) { $hostTag = $candidateTag; break }
                }
                if (-not $hostTag) { throw "Cannot find the exact released host APK: $hostAsset" }
                & gh release download $hostTag --repo ingriddaleusag-dotcom/Koreplay --pattern $hostAsset --dir $baselineDirectory --clobber
                if ($LASTEXITCODE -ne 0) { throw "Cannot download the released host APK for $hostTag." }
            }
            & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") migrate-host-fingerprint --root $root --dist $dist --apk $hostPath
            if ($LASTEXITCODE -ne 0) { throw "Cannot migrate the host fingerprint baseline." }
        }
        if (-not $LocalBaseline) {
            # Preserve the complete restored inventory for a future offline run,
            # even when this release only changes one component.
            foreach ($entry in $restored.plugins.PSObject.Properties) {
                $identity, $abi = $entry.Name.Split('/')
                $filename = "$identity-$abi-v$($entry.Value.version).koreplugin"
                $cacheDirectory = Join-Path $baselineDirectory "plugins\$identity\$abi"
                New-Item -ItemType Directory -Path $cacheDirectory -Force | Out-Null
                Copy-Item -LiteralPath (Join-Path $published $filename) -Destination (Join-Path $cacheDirectory $filename) -Force
            }
        }
    }
    # Restoration may have created versions.json for the first time.
    $versionFile = Join-Path $dist "versions.json"
    if (-not (Test-Path -LiteralPath $versionFile)) { $versionFile = Join-Path $root "tools\plugin-api\versions.json" }
    if (-not $NoBuild) {
        & (Get-Command pwsh -ErrorAction Stop).Source -NoProfile -File (Join-Path $PSScriptRoot "gen-changelog.ps1")
        if ($LASTEXITCODE -ne 0) { throw "Changelog generation failed: $LASTEXITCODE" }
    }

    function Invoke-MobileReleaseBuild([string]$versionsPath) {
        Clear-MobileStage
        New-Item -ItemType Directory -Path $stage -Force | Out-Null
        $env:RELEASE_OUTPUT_DIR = $stage
        $gradleArgs = @(':app-mobile:assembleUniversalRelease', '--console=plain', "-PmobileReleaseVersionFile=$versionsPath")
        if ($PythonExe) { $gradleArgs += "-PpythonExe=$PythonExe" }
        $wheelDir = Join-Path $root "build\pywheels"
        if (Test-Path -LiteralPath $wheelDir) { $gradleArgs += "-PpyWheelDir=$wheelDir" }
        & (Join-Path $root "gradlew.bat") @gradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Build failed: $LASTEXITCODE" }
        & $VerifierPython (Join-Path $PSScriptRoot "ci\package-apk.py")
        if ($LASTEXITCODE -ne 0) { throw "Package verification failed: $LASTEXITCODE" }
    }

    if (-not $NoBuild) { Invoke-MobileReleaseBuild $versionFile }
    else {
        Clear-MobileStage
        New-Item -ItemType Directory -Path $stage -Force | Out-Null
        $env:RELEASE_OUTPUT_DIR = $stage
        & $VerifierPython (Join-Path $PSScriptRoot "ci\package-apk.py")
        if ($LASTEXITCODE -ne 0) { throw "Package verification failed: $LASTEXITCODE" }
    }
    & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") plan --root $root --dist $dist --stage $stage --published $published
    if ($LASTEXITCODE -ne 0) { throw "Release comparison failed: $LASTEXITCODE" }
    $plan = Get-Content -LiteralPath (Join-Path $root "build\mobile-release-plan.json") -Raw | ConvertFrom-Json
    $plannedVersions = Join-Path $root "build\mobile-release-versions.json"
    if ($plan.requiresRebuild -and -not $NoBuild) {
        Invoke-MobileReleaseBuild $plannedVersions
        # 版本号写进了清单，重建后指纹会变，按新产物重新规划一次
        & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") plan --root $root --dist $dist --stage $stage --published $published
        if ($LASTEXITCODE -ne 0) { throw "Release comparison failed: $LASTEXITCODE" }
    } elseif ($NoBuild -and $plan.requiresRebuild) { throw "-NoBuild cannot publish a release whose component versions need incrementing." }

    & $VerifierPython (Join-Path $PSScriptRoot "ci\mobile-release.py") publish --root $root --dist $dist --stage $stage --published $published
    if ($LASTEXITCODE -ne 0) { throw "Release publishing failed: $LASTEXITCODE" }
} finally {
    Pop-Location
    foreach ($key in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($key, $previous[$key], "Process")
    }
}
