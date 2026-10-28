<#
.SYNOPSIS
One-time setup that lets GitHub Actions deploy the server to Cloud Run, with no key or password.

.DESCRIPTION
Run once, signed in to gcloud as the project owner:  .\server\deploy\setup-github-deploys.ps1
Safe to run again: anything that already exists is left as it is.

1. Creates github-deployer, a service account that can only upload images to the buffer
   repository, update the buffer-server service, and run it as buffer-server.
2. Sets up Workload Identity Federation: Google trusts GitHub's own identity tokens, but only from
   this repository's main branch, and lets those runs act as github-deployer for a short time.
#>
param(
    [string]$Project = "buffer-productivity-app",
    [string]$Region = "us-east4",
    [string]$GitHubRepo = "josephmichaud/productivity",
    # The repository's numeric ID, which stays the same if it's renamed or transferred
    # (gh api repos/josephmichaud/productivity --jq .id)
    [string]$GitHubRepoId = "1430260522"
)

$ErrorActionPreference = "Stop"

# Windows PowerShell doesn't stop when gcloud fails, so check each step. -Retries is for granting
# permissions to an account created moments before: Google can take a minute to recognize it.
function Invoke-Step([string]$Description, [scriptblock]$Command, [int]$Retries = 0) {
    Write-Host "==> $Description" -ForegroundColor Cyan
    for ($attempt = 0; ; $attempt++) {
        & $Command
        if ($LASTEXITCODE -eq 0) { return }
        if ($attempt -ge $Retries) { throw "Failed: $Description (exit code $LASTEXITCODE)" }
        Write-Host "    Google may still be setting up the new account; trying again in 10 seconds" -ForegroundColor Yellow
        Start-Sleep -Seconds 10
    }
}

# True if a gcloud "describe" finds the thing, without printing it or the not-found error. Hiding
# gcloud's error output turns it into PowerShell errors, which mustn't stop the script here.
function Test-Exists([scriptblock]$Describe) {
    $ErrorActionPreference = "Continue"
    & $Describe 2>$null | Out-Null
    return $LASTEXITCODE -eq 0
}

if (-not (Get-Command gcloud -ErrorAction SilentlyContinue)) {
    $env:Path = "$env:LOCALAPPDATA\Google\Cloud SDK\google-cloud-sdk\bin;$env:Path"
}

$projectNumber = gcloud projects describe $Project --format="value(projectNumber)"
$deployer = "github-deployer@$Project.iam.gserviceaccount.com"

Invoke-Step "Turning on IAM and the services that exchange GitHub's tokens" {
    gcloud services enable iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com --project=$Project
}

# --- 1. The deployer account and its three permissions ---

if (Test-Exists { gcloud iam service-accounts describe $deployer --project=$Project }) {
    Write-Host "==> github-deployer already exists" -ForegroundColor Cyan
} else {
    Invoke-Step "Creating the github-deployer service account" {
        gcloud iam service-accounts create github-deployer --project=$Project `
            --display-name="GitHub Actions deployer" `
            --description="Deploys buffer-server from GitHub Actions on pushes to main"
    }
}

Invoke-Step "Letting it upload images to the buffer repository" {
    gcloud artifacts repositories add-iam-policy-binding buffer --project=$Project --location=$Region `
        --member="serviceAccount:$deployer" --role=roles/artifactregistry.writer --format=none
} -Retries 6
Invoke-Step "Letting it update the buffer-server service" {
    gcloud run services add-iam-policy-binding buffer-server --project=$Project --region=$Region `
        --member="serviceAccount:$deployer" --role=roles/run.developer --format=none
} -Retries 6
Invoke-Step "Letting it run the server as buffer-server" {
    gcloud iam service-accounts add-iam-policy-binding "buffer-server@$Project.iam.gserviceaccount.com" --project=$Project `
        --member="serviceAccount:$deployer" --role=roles/iam.serviceAccountUser --format=none
} -Retries 6

# --- 2. Trust GitHub's identity tokens from this repository's main branch ---

if (Test-Exists { gcloud iam workload-identity-pools describe github --project=$Project --location=global }) {
    Write-Host "==> The github identity pool already exists" -ForegroundColor Cyan
} else {
    Invoke-Step "Creating the github identity pool" {
        gcloud iam workload-identity-pools create github --project=$Project --location=global `
            --display-name="GitHub Actions"
    }
}

if (Test-Exists { gcloud iam workload-identity-pools providers describe productivity --project=$Project --location=global --workload-identity-pool=github }) {
    Write-Host "==> The productivity provider already exists" -ForegroundColor Cyan
} else {
    Invoke-Step "Trusting tokens from $GitHubRepo, main branch only" {
        gcloud iam workload-identity-pools providers create-oidc productivity --project=$Project `
            --location=global --workload-identity-pool=github `
            --display-name="$GitHubRepo" `
            --issuer-uri="https://token.actions.githubusercontent.com" `
            --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" `
            --attribute-condition="assertion.repository_id == '$GitHubRepoId' && assertion.ref == 'refs/heads/main'"
    }
}

Invoke-Step "Letting those GitHub runs act as github-deployer" {
    gcloud iam service-accounts add-iam-policy-binding $deployer --project=$Project `
        --role=roles/iam.workloadIdentityUser `
        --member="principalSet://iam.googleapis.com/projects/$projectNumber/locations/global/workloadIdentityPools/github/attribute.repository/$GitHubRepo" `
        --format=none
} -Retries 6

Write-Host ""
Write-Host "Done. The workflow's workload_identity_provider is:" -ForegroundColor Green
Write-Host "projects/$projectNumber/locations/global/workloadIdentityPools/github/providers/productivity"
