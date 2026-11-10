# Deploying the server

The hosted server runs on Google Cloud Run, with its database on Neon.

| Piece | Where |
|---|---|
| Server | Cloud Run service `buffer-server`, project `buffer-productivity-app`, region `us-east4` (Virginia) |
| Address | https://buffer-server-227129184881.us-east4.run.app |
| Database | Neon project `buffer`, PostgreSQL 18, AWS `us-east-1` (Virginia), database `neondb` |
| Docker images | Artifact Registry repository `buffer` in `us-east4`, tagged with the commit they were built from |
| Secrets | Secret Manager: `buffer-api-token`, `buffer-db-password` |
| Server's account | `buffer-server@buffer-productivity-app.iam.gserviceaccount.com`, which can only read those two secrets |

Both the server and the database sleep when unused, so the first request after a quiet spell takes
about 15 seconds while they start. Flyway applies any new migrations each time the server starts.

## Deploy

Pushing to `main` deploys automatically: once the GitHub build check passes, its deploy job builds
the image from the tested jar, tags it with the commit and points Cloud Run at it. It only swaps
the image, so the server's settings and secrets stay as `deploy.ps1` last set them. GitHub signs in
to Google Cloud as `github-deployer` with no stored key (see `setup-github-deploys.ps1`).

To deploy by hand (for example to change settings, or if GitHub is down), commit first, then from
the repo root:

```powershell
.\server\deploy\deploy.ps1
```

It runs the server tests, builds the jar and the image, uploads the image and deploys it.
`-SkipTests` skips the tests; `-AllowDirty` deploys uncommitted changes (the image tag then ends in
`-dirty`).

## Logs

In the Cloud Console: Cloud Run > `buffer-server` > Logs. Or from a terminal:

```powershell
gcloud run services logs read buffer-server --region us-east4 --limit 50
```

## Roll back

Each deploy creates a new revision. To send all traffic back to an earlier one:

```powershell
gcloud run revisions list --service buffer-server --region us-east4
gcloud run services update-traffic buffer-server --region us-east4 --to-revisions REVISION=100
```

Images older than a week are deleted, but the newest three builds are always kept
(`image-cleanup-policy.json`).

## Apps

Release builds talk to the hosted server. Development builds can use either: pick "(local)" or
"(hosted)" in the run configurations ("Buffer Dev on phone", "Desktop (hot reload)"). Buffer Dev
remembers the last choice when opened from the home screen. Without a choice, they use
`buffer.server` in `local.properties` (`local` or `hosted`, default `local`), which also accepts
`-Pbuffer.server=...` on the command line. "Hosted" means your real tickets.

- The hosted address is `buffer.release.apiBaseUrl` in `gradle.properties`.
- The hosted API token (`buffer.release.apiToken`) and the Android signing key settings
  (`buffer.release.storeFile`, `storePassword`, `keyAlias`, `keyPassword`) are in the git-ignored
  `local.properties`. The token is the same value as the `buffer-api-token` secret.
- Android: `.\gradlew :android:assembleRelease` makes `android/build/outputs/apk/release/android-release.apk`.
  Debug builds install as a separate app, "Buffer Dev".
- To update the phone, double-click `install-phone.cmd` in the repo root: it builds the release app
  and installs it over Wi-Fi, keeping its data. Pair the phone once first: turn on Settings >
  Developer options > Wireless debugging (same Wi-Fi as the PC), then in Android Studio use Device
  Manager > Pair Devices Using Wi-Fi and scan the QR code from the phone. After that, the phone only
  needs Wireless debugging switched on.
- Desktop: `.\gradlew :desktop:createDistributable` makes the app under
  `desktop/build/compose/binaries/main/app/`.
- To update the PC, double-click `install-desktop.cmd` in the repo root: it builds the release app,
  installs it to `%LOCALAPPDATA%\Programs\Buffer` and puts a "Buffer" shortcut on the desktop. Close
  Buffer first, since Windows won't replace files it has open. Rebuilding the repo doesn't change
  the installed app, so it only gets new code when you run this. Once the shortcut exists, the
  "Install desktop app" run configuration (`.\gradlew :desktop:installDesktop`) updates it from
  IntelliJ.

Keep a backup of the signing key: an Android app signed with a different key can't update it, only
replace it.

## One-time setup

Already done for `buffer-productivity-app`; this is how to recreate it.

1. Create a Google Cloud project with billing and a budget alert, then install the gcloud CLI and run
   `gcloud init`.
2. Turn on the services:
   ```powershell
   gcloud services enable run.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com
   ```
3. Create the image repository, its cleanup policy, and let Docker upload to it:
   ```powershell
   gcloud artifacts repositories create buffer --repository-format=docker --location=us-east4
   gcloud artifacts repositories set-cleanup-policies buffer --location=us-east4 --policy=server\deploy\image-cleanup-policy.json --no-dry-run
   gcloud auth configure-docker us-east4-docker.pkg.dev
   ```
4. Create a Neon project (PostgreSQL 18, AWS US East). Copy `cloud-run.env.example.yaml` to
   `cloud-run.env.yaml` and fill in the host, database and username from its connection string.
5. Create the secrets, in `us-east4`. In Secret Manager in the Cloud Console:
   - `buffer-db-password`: the password from the Neon connection string
   - `buffer-api-token`: a long random value, different from the local token. The apps' release
     builds need the same value.
6. Create the server's account and let it read the secrets:
   ```powershell
   gcloud iam service-accounts create buffer-server --display-name="Buffer server (Cloud Run)"
   gcloud secrets add-iam-policy-binding buffer-api-token --member=serviceAccount:buffer-server@buffer-productivity-app.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   gcloud secrets add-iam-policy-binding buffer-db-password --member=serviceAccount:buffer-server@buffer-productivity-app.iam.gserviceaccount.com --role=roles/secretmanager.secretAccessor
   ```
7. Run `deploy.ps1` once, then let the apps reach the server without a Google sign-in. The API token
   is what guards everything except `/actuator/health`.
   ```powershell
   gcloud run services add-iam-policy-binding buffer-server --region=us-east4 --member=allUsers --role=roles/run.invoker
   ```
8. Let GitHub deploy: run `.\server\deploy\setup-github-deploys.ps1` once. It creates
   `github-deployer` and lets runs from this repository's `main` branch act as it.
