$ErrorActionPreference = 'Stop'
$src = Resolve-Path "$PSScriptRoot/../../mpsync/core/src/main/java"
$dest = Resolve-Path "$PSScriptRoot/../mpserver-core/src/main/java"
foreach ($file in Get-ChildItem -LiteralPath $src -Filter *.java -File -Recurse) {
    if (Select-String -LiteralPath $file.FullName -Pattern '^import (net\.minecraft|net\.fabricmc|org\.bukkit|com\.mojang)\.' -Quiet) {
        throw "Platform import in core"
    }
    $target = Join-Path $dest ([IO.Path]::GetRelativePath($src.Path, $file.FullName))
    Copy-Item -LiteralPath $file.FullName -Destination $target
}
