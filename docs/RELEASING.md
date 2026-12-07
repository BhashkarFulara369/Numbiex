# Release packages

Build local review packages without publishing them:

```powershell
.\scripts\package-release.ps1
```

The script writes versioned packages under `build/release-packages/`: a debug-signed Android preview APK, an Android release APK (signed only when release signing is configured), a Windows x64 MSI, a web share-viewer ZIP, and SHA-256 checksums. An unsigned release APK is not installable until it is signed. The debug preview APK is installable but is not a production update channel.

For a production Android APK, create a keystore outside the repository and set these environment variables for the Gradle process:

```powershell
$env:ANDROID_KEYSTORE_FILE = 'C:\path\outside\repo\numbiex-release.jks'
$env:ANDROID_KEYSTORE_PASSWORD = 'your-keystore-password'
$env:ANDROID_KEY_ALIAS = 'numbiex'
$env:ANDROID_KEY_PASSWORD = 'your-key-password'
.\gradlew.bat :androidApp:assembleRelease
```

Push a tag such as `v1.0.0-preview.1` to publish a GitHub prerelease with the Windows MSI, Android preview APK, web viewer ZIP, and checksums. To also include a signed Android release APK, configure the repository Actions secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. The Base64 value contains the keystore file.

The MSIX task is a separate Microsoft Store packaging route and requires the Windows SDK Deployment Tools. Store submission still requires the Partner Center identity, listing, certification, and a signed Store upload. See the [release workflow](../.github/workflows/release.yml).

## Microsoft Store package

From Windows, install the Windows SDK **Deployment Tools** so that `MakeAppx.exe` is available, then run:

```powershell
.\gradlew.bat :desktopApp:packageMsix
```

The task writes an unsigned `desktopApp/build/compose/binaries/msix/Numbiex_1.0.0.0_x64.msix` with the project's Partner Center identity. Update the four-part version for later submissions. The Store signs this package after certification.
