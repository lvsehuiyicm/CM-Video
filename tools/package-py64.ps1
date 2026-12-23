# Compatibility entry point: mobile now ships one universal host and external plugins.
param(
    [string]$JavaHome = "",
    [string]$PythonExe = "",
    [string]$VerifierPython = "python",
    [switch]$NoBuild
)
& (Join-Path $PSScriptRoot "package-mobile.ps1") @PSBoundParameters
