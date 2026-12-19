$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot

flutter pub get
flutter build web --release `
  --dart-define=APP_ENV=production `
  --dart-define=PROD_BASE_URL= `
  --dart-define=BYPASS_LOGIN=false

Write-Host "Flutter Web built: $projectRoot\build\web" -ForegroundColor Green
