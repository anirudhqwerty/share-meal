param([string]$OutputDirectory = 'target')
$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $projectDirectory 'target/application.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'Build first: .\mvnw.cmd verify' }
$output = [IO.Path]::GetFullPath((Join-Path $projectDirectory $OutputDirectory))
New-Item -ItemType Directory -Path $output -Force | Out-Null
$bundle = Join-Path $output ('eb-bundle-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $bundle | Out-Null
Copy-Item -LiteralPath $jar -Destination (Join-Path $bundle 'application.jar')
Copy-Item -LiteralPath (Join-Path $projectDirectory 'Procfile') -Destination $bundle
Copy-Item -LiteralPath (Join-Path $projectDirectory '.ebextensions') -Destination $bundle -Recurse
Copy-Item -LiteralPath (Join-Path $projectDirectory '.platform') -Destination $bundle -Recurse
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression
$archive = Join-Path $output ('share-meal-java-' + [Guid]::NewGuid().ToString('N') + '.zip')
$zip = [IO.Compression.ZipFile]::Open($archive, [IO.Compression.ZipArchiveMode]::Create)
try {
    Get-ChildItem -LiteralPath $bundle -Recurse -File | ForEach-Object {
        $entry = $_.FullName.Substring($bundle.Length + 1).Replace('\', '/')
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $entry, [IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally { $zip.Dispose() }
Write-Output $archive
