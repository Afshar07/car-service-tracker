# Android wrapper and widget

## Ownership and sources

`capacitor/capacitor.config.ts` points the wrapper at `../.output/public`. `capacitor/package.json` declares Capacitor Android/core/CLI 8.5.0, Camera 8.2.4, and scripts for `sync` and `open`. The PWA remains the primary application.

Capture uses explicit camera/library sources via `app/utils/image-capture.client.ts`, bypassing WebView chooser fallback. The manifest queries `IMAGE_CAPTURE`; FileProvider exposes app-private `Pictures/` for temporary captures. No camera/storage permissions or gallery saving are enabled. Android ignores the rear-direction option and delegates lens selection to the system camera app.

Native sources under `capacitor/android/app/src/main/java/com/afshar/carservicetracker/`:

- `MainActivity.kt`: registers `CarWidget`, `MileageBackup`, `MlKitOcr` and `AppUpdate` with Capacitor.
- `MileageBackupPlugin.kt`: atomically stores/reads the on-device history backup and opens the Android share sheet for JSON exports through the existing cache FileProvider.
- `MlKitOcrPlugin.kt`: `recognize({ image: base64 }) → { text }` using bundled `com.google.mlkit:text-recognition` (about 4 MB, offline; images are decoded with a 2048 px long-edge cap, OutOfMemoryError rejects so the web side falls back; no Play Services model download, no network permission). Registered in `MainActivity.kt`.
- `AppUpdatePlugin.kt`: checks the project's latest stable GitHub release, downloads the exact APK/checksum to app cache, verifies SHA-256, package identity, version and installed signer, then requests the system installer. No arbitrary download URLs are accepted from the web layer. Android permission and installer confirmation remain user-controlled.
- `CarWidgetPlugin.kt`: persists snapshots, returns widget status, and requests launcher pinning.
- `CarServiceWidgetProvider.kt`: renders the full overview with Android RemoteViews and opens the app when tapped.
- `CompactServiceWidgetProvider.kt` and `CompactServiceState.kt`: independent 2 × 2 monochrome service dial rendering the same snapshot with a 24-dot circular remaining interval gauge and date/status.

Widget layout, backgrounds and provider metadata live under `capacitor/android/app/src/main/res/`; registration is in `capacitor/android/app/src/main/AndroidManifest.xml`.

## Launcher icon

Android versions before API 26 keep the existing legacy drawable through the mipmap alias. Android 8+ uses an adaptive icon with the existing dark/lime colors and a centered transparent odometer glyph inside the adaptive safe area. Android 13+ has a separate single-color alpha mask for launchers with themed-icon support. NothingOS and other launchers choose the resulting tint and mask; the app does not force the user's theme. No PWA icon or widget layout is changed.

## Bridge contract

`app/types/car-widget.ts` and `app/utils/car-widget.client.ts` define the web/native boundary. Calls require a native platform, the available `CarWidget` plugin, and Capacitor's `nativePromise` bridge.

- `update(state)`: optional estimated mileage and remaining-km numbers, required service status and update timestamp. Optional remaining fraction and estimated service date label support the compact dial; native code rounds numbers, saves the snapshot to private SharedPreferences, and refreshes widget instances.
- `getStatus()`: reports whether widgets are added, their combined count and the two variant counts.
- `requestPin({ variant })`: reports pin support and whether the request was issued, not proof that the launcher/user completed placement.

`useCarData()` computes and pushes snapshots after load and each data/settings mutation. `index.vue` checks widget status on mount and when the document becomes visible. Web update failures are caught/logged; native availability gates the widget UI. The Android-only update entry uses the shared `AppDialog` and tokens; browser PWA updates are unchanged. GitHub API and release asset requests occur only after a manual check/download, not in the background. The app never uninstalls an older version.

## Behavior and limitations

The overview shows estimated mileage plus service distance/status or setup guidance. The compact dial shows estimated remaining distance, radial remaining interval dots, and an estimated date or due status. Both share the private snapshot, with no background scheduler; pinning one does not remove or hide the other from the launcher. It retains the last snapshot while closed/offline. It does not store reading history, reimplement mileage rules, or run periodic/background/network updates. Pin requests require Android 8+ and launcher support; tapping opens the main application.

## Build and release references

`docs/android-widget.md` documents Node 22+/pnpm, JDK 25, Gradle 9.1.0, SDK Platform 36, and Build-Tools 35.0.0. Android Studio is optional. Checked-in configuration uses min SDK 24, compile/target SDK 36, Java/Kotlin bytecode target 21, Android Gradle Plugin 8.13.0, and Kotlin 2.2.20. The wrapper properties still select Gradle 8.14.3; the current JDK 25 build uses global Gradle 9.1.0 directly. Do not describe the wrapper as already migrated.

Setup from the repository root:

```sh
pnpm install
pnpm --dir capacitor install --ignore-workspace
pnpm --dir capacitor sync
export ANDROID_HOME="$HOME/Android/Sdk"
gradle -p capacitor/android --no-daemon assembleDebug
```

`sync` first runs root static generation, then `cap sync android`; `open` optionally opens Android Studio. There is no separate package build script for the native APK. `app/utils/image-capture.client.ts` uses the Camera plugin via the native bridge for explicit camera/library selection; it only fetches same-origin `/_capacitor_file_/` URLs. Browser/PWA capture retains file inputs. See `ocr.md` for capture validation and `docs/android-widget.md` for native permission/FileProvider constraints. Inspect `.github/workflows/android-release.yml` before modifying release behavior.

The current workflow uses Node 22, pnpm 10, Temurin JDK 25 and Gradle 9.1.0, runs unit tests/typechecking, generates/syncs the web app, then runs `gradle --no-daemon :app:testReleaseUnitTest :app:assembleRelease` in `capacitor/android`. Build-Tools 35.0.0 align, sign, and verify the APK using repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Passwords are passed via environment references; the decoded keystore lives in a private runner temporary directory and is removed when the signing step exits. Only the verified signed APK and SHA-256 file are uploaded directly as release assets. APK package identity, versionName, and versionCode must match the plan. This produces an APK for direct distribution, not a Play Store AAB. See `docs/android-widget.md` for secret setup. A Gradle version bump on main triggers the release workflow; main-only manual dispatch is available for retries. CI checks version and code against historical tags, reserves the tested commit's matching tag, uploads both verified assets to a draft, then publishes. Release-candidate PRs validate the release plan only; the main release job performs the web tests, typecheck, native release tests, release lint, APK build, signing and verification once. Ordinary PRs run web checks and, when native files change, native unit tests/lint without packaging an APK. There is no release-event build trigger. Serialized release jobs never overwrite public releases. The checked-in wrapper still targets Gradle 8.14.3; CI selects Gradle 9.1.0 directly. Version codes are maintained in `capacitor/android/app/build.gradle`, not assigned by CI.

Do not repair wrapper files by regenerating the existing platform with `cap add android`. A wrapper properties file alone does not establish that wrapper scripts/JAR are available. Preserve Kotlin integration, resources and manifest entries during deliberate platform regeneration. Build outputs, caches, copied web assets and generated plugin files are ignored; native source and dependency lockfiles remain versioned. SDK XML and upstream Gradle deprecation warnings remain with current dependencies; a passing dry-run is not compilation or signature verification.

`scripts/release-plan.mjs` defines the release gate and checks APK metadata.
`pnpm release` optionally prompts for a stable GitHub.com version bump on clean,
synchronized main, and with confirmation commits/pushes only the Gradle file.
It never requires gh credentials, tags, or publishes a release. For agent-driven
releases, merge the version-bump PR plus optional `releases/vX.Y.Z.md` notes; CI
does all publication using the repository token. Rerun a failed build at its
original commit rather than incrementing again. Never move published tags.
See `docs/android-widget.md` for recovery.

Changes across TypeScript and Kotlin must preserve the snapshot contract and use the same service-status values. Native verification requires an Android build and device/emulator/launcher checks, not just Nuxt typechecking.

The menu version comes from `scripts/app-version.mjs`, which reads Gradle `versionName` during Nuxt configuration and exposes `appConfig.version`. Release bumps need no separate UI-version write; rebuild web assets after bumping.
