<#
.SYNOPSIS
    مشغّل مباشر لمنصة التعليم الإلكتروني بمحافظة تعز على Windows بدون Docker.
.DESCRIPTION
    يتحقق من تثبيت Java 21 و Node.js و Maven، ثم يفتح نافذتي PowerShell
    لتشغيل الخلفية (Spring Boot :8080) والواجهة الأمامية (Next.js :3000) تلقائياً.
#>

$ErrorActionPreference = "Stop"
$RootDir = Split-Path -Parent $PSScriptRoot

Write-Host "=== فحص أدوات التشغيل على Windows ===" -ForegroundColor Cyan
foreach ($cmd in @("java", "mvn", "node", "npm")) {
    if (-not (Get-Command $cmd -ErrorAction SilentlyContinue)) {
        Write-Host "خطأ: الأداة '$cmd' غير مثبتة أو غير مضافة إلى PATH." -ForegroundColor Red
        exit 1
    }
}

Write-Host "✓ جميع الأدوات (Java, Maven, Node, npm) جاهزة." -ForegroundColor Green

$BackendCmd = @"
Set-Location '$RootDirackend'
`$env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://localhost:5432/taiz_elearning'
`$env:SPRING_DATASOURCE_USERNAME = 'taiz_edu_app'
`$env:SPRING_DATASOURCE_PASSWORD = 'TaizStrongDbPassword2026!'
`$env:TAIZ_JWT_SECRET = 'TaizGovernorateMinistryOfEducationSuperSecretSigningKey2026ForProductionUseOnly!'
mvn spring-boot:run
"@

$FrontendCmd = @"
Set-Location '$RootDirrontend'
if (-not (Test-Path 'node_modules')) { npm install }
`$env:NEXT_PUBLIC_API_BASE_URL = 'http://localhost:8080/api/v1'
npm run dev
"@

Write-Host "تشغيل الخلفية (Spring Boot :8080)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", $BackendCmd

Write-Host "تشغيل الواجهة الأمامية (Next.js :3000)..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList "-NoExit", "-Command", $FrontendCmd

Write-Host "بعد اكتمال الإقلاع (30-60 ثانية)، افتح المتصفح على: http://localhost:3000" -ForegroundColor Green
