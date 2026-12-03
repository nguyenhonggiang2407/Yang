param(
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][ValidatePattern('^[0-9a-f]{40}$')][string]$SourceRevision,
    [ValidatePattern('^[0-9]+\.[0-9]+\.[0-9]+$')][string]$Version = '1.0.0'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw 'Build the Windows portable package on Windows with a Windows x64 JDK.'
}
$ProjectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$TargetRoot = [IO.Path]::GetFullPath((Join-Path $ProjectRoot 'target'))
$JdkHome = [IO.Path]::GetFullPath($JdkHome)
$JavaBin = Join-Path $JdkHome 'bin'
foreach ($Tool in @('java.exe','jlink.exe','jpackage.exe')) {
    if (-not (Test-Path -LiteralPath (Join-Path $JavaBin $Tool) -PathType Leaf)) {
        throw "Missing JDK tool: $Tool"
    }
}
$JdkRelease = Get-Content -LiteralPath (Join-Path $JdkHome 'release') -Raw
if ($JdkRelease -notmatch 'OS_ARCH="(amd64|x86_64)"') { throw 'Use a Windows x64 JDK.' }
$Jar = Join-Path $TargetRoot 'YangChat.jar'
if (-not (Test-Path -LiteralPath $Jar -PathType Leaf)) { throw 'Build target/YangChat.jar first with Maven verify.' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$JarArchive = [IO.Compression.ZipFile]::OpenRead($Jar)
try {
    $ManifestEntry = $JarArchive.GetEntry('META-INF/MANIFEST.MF')
    if ($null -eq $ManifestEntry) { throw 'JAR manifest missing.' }
    $Reader = [IO.StreamReader]::new($ManifestEntry.Open())
    try { $Manifest = $Reader.ReadToEnd() -replace '\r?\n ', '' } finally { $Reader.Dispose() }
} finally { $JarArchive.Dispose() }
if (-not $Manifest.Contains("Source-Revision: $SourceRevision")) {
    throw 'JAR Source-Revision differs from requested source; rebuild with -DsourceRevision=<SHA>.'
}
if (-not $Manifest.Contains('Main-Class: yangchat.YangChat')) { throw 'Unexpected JAR entry point.' }
foreach ($Notice in @('README.md','LICENSE','THIRD_PARTY_NOTICES.md')) {
    if (-not (Test-Path -LiteralPath (Join-Path $ProjectRoot $Notice) -PathType Leaf)) { throw "Missing public package notice: $Notice" }
}
$ReleaseRoot = Join-Path $TargetRoot 'release'
New-Item -ItemType Directory -Path $ReleaseRoot -Force | Out-Null
$ArchivePath = Join-Path $ReleaseRoot "YangChat-$Version-windows-x64.zip"
if (Test-Path -LiteralPath $ArchivePath) { throw "Refusing to replace an existing release archive: $ArchivePath" }
# Each build owns a fresh staging directory. No recursive deletion is performed.
$RunId = $SourceRevision.Substring(0,12) + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8)
$StagingRoot = [IO.Path]::GetFullPath((Join-Path $TargetRoot "package-windows/$RunId"))
if (-not $StagingRoot.StartsWith($TargetRoot + [IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) {
    throw 'Unexpected staging path outside target/.'
}
$InputRoot = Join-Path $StagingRoot 'input'
$RuntimeRoot = Join-Path $StagingRoot 'runtime'
$ImageRoot = Join-Path $StagingRoot 'image'
New-Item -ItemType Directory -Path $InputRoot,$ImageRoot -Force | Out-Null
Copy-Item -LiteralPath $Jar -Destination (Join-Path $InputRoot 'YangChat.jar')
foreach ($Notice in @('README.md','LICENSE','THIRD_PARTY_NOTICES.md')) {
    Copy-Item -LiteralPath (Join-Path $ProjectRoot $Notice) -Destination (Join-Path $InputRoot $Notice)
}
$LicenseRoot = Join-Path $ProjectRoot 'LICENSES'
if (Test-Path -LiteralPath $LicenseRoot -PathType Container) {
    Copy-Item -LiteralPath $LicenseRoot -Destination (Join-Path $InputRoot 'LICENSES') -Recurse
}
$DocumentRoot = Join-Path $ProjectRoot 'docs'
if (Test-Path -LiteralPath $DocumentRoot -PathType Container) {
    foreach ($Document in Get-ChildItem -LiteralPath $DocumentRoot -File -Recurse) {
        if ($Document.LinkType -or $Document.Extension.ToLowerInvariant() -notin @('.md','.txt','.json','.png','.jpg','.jpeg','.webp')) {
            throw "Unexpected public documentation input: $($Document.FullName)"
        }
    }
    Copy-Item -LiteralPath $DocumentRoot -Destination (Join-Path $InputRoot 'docs') -Recurse
}
[IO.File]::WriteAllText((Join-Path $InputRoot 'SOURCE-REVISION.txt'), "$SourceRevision`n", [Text.UTF8Encoding]::new($false))
& (Join-Path $JavaBin 'jlink.exe') --add-modules java.desktop,java.logging --strip-debug --no-header-files --no-man-pages --compress=2 --output $RuntimeRoot
if ($LASTEXITCODE -ne 0) { throw "jlink failed ($LASTEXITCODE)." }
if (-not (Test-Path -LiteralPath (Join-Path $RuntimeRoot 'legal') -PathType Container)) { throw 'Runtime legal notices missing.' }
& (Join-Path $JavaBin 'jpackage.exe') --type app-image --name YangChat --app-version $Version --vendor 'YangChat contributors' --description 'Small-room desktop chat from Yang. Localhost by default.' --input $InputRoot --main-jar YangChat.jar --main-class yangchat.YangChat --runtime-image $RuntimeRoot --dest $ImageRoot
if ($LASTEXITCODE -ne 0) { throw "jpackage failed ($LASTEXITCODE)." }
$AppRoot = Join-Path $ImageRoot 'YangChat'
$Executable = Join-Path $AppRoot 'YangChat.exe'
if (-not (Test-Path -LiteralPath $Executable -PathType Leaf)) { throw 'Portable launcher missing.' }
$RunMe = @"
YangChat $Version - Windows x64 portable

Extract this entire ZIP to a writable folder, then open YangChat.exe.
Keep app/ and runtime/ beside the executable. No system Java or administrator
installation is required. This is a portable application, not an MSI installer.

Open Server first and start it, then open Client windows with different names.
Default: 127.0.0.1:1201 (same-machine demo). LAN must be explicitly enabled.
No TLS, accounts, encryption, durable message history or Internet deployment.
Read app/README.md and app/THIRD_PARTY_NOTICES.md before non-local use.
The bundled OpenJDK runtime retains its notices under runtime/legal/.

Source: https://github.com/nguyenhonggiang2407/Yang
Revision: $SourceRevision
"@
[IO.File]::WriteAllText((Join-Path $AppRoot 'RUN-ME.txt'),$RunMe,[Text.UTF8Encoding]::new($false))
Compress-Archive -LiteralPath $AppRoot -DestinationPath $ArchivePath -CompressionLevel Optimal
if (-not (Test-Path -LiteralPath $ArchivePath -PathType Leaf)) { throw 'Package ZIP missing.' }
$Record = [ordered]@{
    file = [IO.Path]::GetFileName($ArchivePath)
    bytes = (Get-Item -LiteralPath $ArchivePath).Length
    sha256 = (Get-FileHash -LiteralPath $ArchivePath -Algorithm SHA256).Hash.ToLowerInvariant()
    sourceRevision = $SourceRevision
    platform = 'windows-x64'
    runtimeIncluded = $true
    launcherAuthenticodeStatus = (Get-AuthenticodeSignature -LiteralPath $Executable).Status.ToString()
    imageRelativeToTarget = "package-windows/$RunId/image/YangChat"
}
$Record | ConvertTo-Json | Set-Content -LiteralPath ($ArchivePath + '.json') -Encoding utf8
$Record | ConvertTo-Json
