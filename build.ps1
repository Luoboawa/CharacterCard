param(
    [Parameter(Mandatory=$true)][string]$Libraries,
    [Parameter(Mandatory=$true)][string]$PlaceholderApi,
    [Parameter(Mandatory=$true)][string]$LuckPermsApi
)
$ErrorActionPreference="Stop"
$cp = ((Get-ChildItem -LiteralPath $Libraries -File -Recurse -Filter '*.jar').FullName + @((Resolve-Path $PlaceholderApi).Path,(Resolve-Path $LuckPermsApi).Path)) -join ';'
$classes=Join-Path $PSScriptRoot "build/classes-$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$src=(Get-ChildItem "$PSScriptRoot/src/main/java" -File -Recurse -Filter '*.java').FullName
$argfile=Join-Path $PSScriptRoot "build/compile.args"
@('-cp',('"'+$cp.Replace('\','/')+'"')) | Set-Content -LiteralPath $argfile -Encoding utf8NoBOM
& javac "-J-Duser.language=en" -proc:none --release 25 -encoding UTF-8 "@$argfile" -d $classes $src
if($LASTEXITCODE){throw "Compile failed"}
& jar --create --file "$PSScriptRoot/build/CharacterCard-1.0.1.jar" -C $classes . -C "$PSScriptRoot/src/main/resources" .
if($LASTEXITCODE){throw "Jar failed"}
