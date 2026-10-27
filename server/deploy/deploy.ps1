<#
.SYNOPSIS
Tests and builds the server, uploads its Docker image and deploys it to Cloud Run.

.DESCRIPTION
Run from anywhere in the repo:  .\server\deploy\deploy.ps1

Needs gcloud (signed in), Docker running, and server/deploy/cloud-run.env.yaml (copy
cloud-run.env.example.yaml). See README.md in this folder for the one-time setup.

The image is tagged with the current commit so you can always tell what's running, so this refuses
to deploy uncommitted changes unless -AllowDirty is given (the tag then ends in "-dirty").
#>
param(
    [string]$Project = "buffer-productivity-app",
    [string]$Region = "us-east4",
    [string]$Service = "buffer-server",
    [switch]$AllowDirty,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"

# Windows PowerShell doesn't stop when a program like gcloud or docker fails, so check each one
function Invoke-Step([string]$Description, [scriptblock]$Command) {
    Write-Host "==> $Description" -ForegroundColor Cyan
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "Failed: $Description (exit code $LASTEXITCODE)" }
}

# A terminal opened before gcloud was installed doesn't have it on PATH yet
if (-not (Get-Command gcloud -ErrorAction SilentlyContinue)) {
    $env:Path = "$env:LOCALAPPDATA\Google\Cloud SDK\google-cloud-sdk\bin;$env:Path"
}

$repoRoot = (Resolve-Path "$PSScriptRoot\..\..").Path
$envFile = Join-Path $PSScriptRoot "cloud-run.env.yaml"
if (-not (Test-Path $envFile)) {
    throw "Missing $envFile. Copy cloud-run.env.example.yaml to it and fill in the database details."
}

Push-Location $repoRoot
try {
    $tag = git rev-parse --short HEAD
    if (git status --porcelain) {
        if (-not $AllowDirty) { throw "There are uncommitted changes. Commit them first, or pass -AllowDirty." }
        $tag = "$tag-dirty"
    }
    $image = "$Region-docker.pkg.dev/$Project/buffer/server:$tag"

    if (-not $SkipTests) {
        Invoke-Step "Running the server tests" { .\gradlew.bat :server:test -q }
    }
    Invoke-Step "Building the jar" { .\gradlew.bat :server:bootJar -q }
    Invoke-Step "Building the image $image" { docker build -q -t $image server }
    Invoke-Step "Uploading the image" { docker push -q $image }

    # Leaves public access as it is; the API token is what guards the API
    Invoke-Step "Deploying to Cloud Run" {
        gcloud run deploy $Service `
            --project=$Project `
            --region=$Region `
            --image=$image `
            --service-account="buffer-server@$Project.iam.gserviceaccount.com" `
            --env-vars-file=$envFile `
            --set-secrets="BUFFER_API_TOKEN=buffer-api-token:latest,SPRING_DATASOURCE_PASSWORD=buffer-db-password:latest" `
            --cpu=1 `
            --memory=1Gi `
            --cpu-boost `
            --min-instances=0 `
            --max-instances=2
    }
} finally {
    Pop-Location
}
