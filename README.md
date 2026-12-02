# ShreeCast — Native Android WiFi Media Casting App

**ShreeCast** is a native **Kotlin + Jetpack Compose** Android application (`minSdk = 26`, `targetSdk = 35`) that discovers DLNA/UPnP `MediaRenderer` Smart TVs on your local WiFi network and casts local videos and photos directly from your phone without cloud accounts, login, or internet access.

---

## A. Project Overview & Tech Stack

| Component | Configuration |
|---|---|
| Language | Kotlin `2.0.21` |
| UI Framework | Jetpack Compose + Material 3 (`Compose BOM 2024.11.00`) |
| Android Gradle Plugin | `8.7.3` |
| Gradle Wrapper | `8.9` (`gradle-8.9-bin.zip`) |
| Java / JVM Target | Java `17` |
| SDK Versions | `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26` (Android 8.0+) |
| Module | `:app` (`applicationId = "com.shreecast.app"`) |
| DLNA / UPnP Engine | `org.jupnp` `3.0.3` (`jupnp-core`, `jupnp-support`, `jupnp-android`) |
| Persistence | AndroidX DataStore Preferences `1.1.1` |
| Media Thumbnails | Coil 3 (`coil-compose`, `coil-video`) `3.0.4` |

### Key Project Files
```
ShreeCast/
|-- gradlew                             # Unix/macOS Gradle Wrapper script
|-- gradlew.bat                         # Windows Gradle Wrapper script
|-- settings.gradle.kts                 # Root project name ("ShreeCast") & :app module
|-- build.gradle.kts                    # Top-level AGP & Kotlin plugin declarations
|-- gradle.properties                   # JVM heap, AndroidX, non-transitive R class
|-- gradle/
|   |-- libs.versions.toml              # Centralized dependency & plugin versions
|   |-- wrapper/
|       |-- gradle-wrapper.jar          # Official Gradle 8.9 wrapper launcher
|       |-- gradle-wrapper.properties   # Official Gradle 8.9-bin distribution URL
|-- app/
|   |-- build.gradle.kts                # :app Android, Compose, SDK & dependency config
|   |-- proguard-rules.pro              # R8 rules for jUPnP, SLF4J/Logback, Coil 3
|   |-- src/
|       |-- main/                       # Kotlin sources, AndroidManifest, XML/res
|       |-- test/                       # JVM unit tests
|       |-- androidTest/                # Android instrumented UI & HTTP tests
|-- README.md
|-- .gitignore
```

---

## B. Prerequisites on Windows (Required Before Building)

1. **Java Development Kit (JDK 17)**
   - Install **Eclipse Temurin JDK 17** or **Android Studio's bundled JBR 17**.
   - Verify in PowerShell or Command Prompt:
     ```powershell
     java -version
     ```
     Ensure it shows version `17.x.x` (AGP `8.7.3` + Kotlin `2.0.21` require JDK 17; avoid JDK 23+ if you encounter Gradle daemon incompatibilities).
   - Set `JAVA_HOME` (Example):
     ```powershell
     setx JAVA_HOME "C:\Program Files\Eclipse Adoptium\jdk-17.0.13.11-hotspot"
     ```
2. **Android SDK (Platform 35 & Build-Tools 35.0.0)**
   - Installed automatically if you have Android Studio, or via Android **Command-line Tools (`sdkmanager`)**:
     ```powershell
     sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
     ```
   - Typical Windows Android SDK location:
     `C:\Users\<YourUsername>\AppData\Local\Android\Sdk`
   - Set `ANDROID_HOME` (or configure `local.properties`, see Section D):
     ```powershell
     setx ANDROID_HOME "%LOCALAPPDATA%\Android\Sdk"
     ```
3. **Google Antigravity** (or Android Studio) installed on Windows 10 / 11.

---

## C. Extracting and Opening the Project in Google Antigravity

1. Download **`ShreeCast_Android_Complete_Project.zip`**.
2. Extract it to a short path without spaces (recommended on Windows), for example:
   `C:\Projects\ShreeCast`
   Make sure `C:\Projects\ShreeCast\settings.gradle.kts` and `C:\Projects\ShreeCast\gradlew.bat` sit directly inside that folder (avoid nested duplicate folders).
3. Launch **Google Antigravity**.
4. Click **Open Folder** and select `C:\Projects\ShreeCast`.
5. Open the integrated terminal inside Antigravity (`Ctrl + ~` or **Terminal -> New Terminal**).

---

## D. Configuring Android SDK (`local.properties` or `ANDROID_HOME`)

This portable project intentionally omits `local.properties` because SDK paths vary per PC.

- **Option 1 (Recommended)**: Set the `ANDROID_HOME` environment variable to your SDK folder (`C:\Users\<YourUsername>\AppData\Local\Android\Sdk`). Gradle automatically detects it.
- **Option 2**: Create a file named `local.properties` in `C:\Projects\ShreeCast\local.properties` with **double backslashes** or **forward slashes**:
  ```properties
  sdk.dir=C:\\Users\\YourUsername\\AppData\\Local\\Android\\Sdk
  ```

---

## E. Verifying the Gradle Wrapper

In the Antigravity terminal at `C:\Projects\ShreeCast`, run:

```powershell
.\gradlew.bat --version
```

First run will download Gradle `8.9` from `services.gradle.org` (internet required on first build) and print **Gradle 8.9** along with your JVM 17 details.

---

## F. Building the Debug APK

Clean any stale state and assemble the debug APK:

```powershell
.\gradlew.bat clean
.\gradlew.bat assembleDebug
```

> Note: The first build downloads AndroidX, Compose, Coil 3, and jUPnP dependencies from Google Maven and Maven Central, which may take a few minutes.

---

## G. Generated Debug APK Output Location

Once `BUILD SUCCESSFUL` appears, your installable APK is located at:

```
app\build\outputs\apk\debug\app-debug.apk
```

Full example path:
`C:\Projects\ShreeCast\app\build\outputs\apk\debug\app-debug.apk`

---

## H. Installing the APK on a Real Android Phone

### Method 1: Copy & Install Manually
1. Copy `app-debug.apk` to your Android phone via USB or file transfer.
2. Open the APK on your phone and allow **"Install unknown apps"** when prompted.

### Method 2: Install via USB Debugging (`adb`)
1. Enable **Developer options** and **USB debugging** on your Android 8.0+ phone.
2. Connect the phone via USB and accept the RSA debugging prompt on the phone.
3. Run:
   ```powershell
   adb devices
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```

---

## I. Building a Signed Release APK (`assembleRelease`)

The `release` build type enables R8 shrinking and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`). To produce an installable release APK:

1. Generate a release keystore (once):
   ```powershell
   keytool -genkey -v -keystore shreecast-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias shreecast
   ```
2. Configure `signingConfigs` in `app/build.gradle.kts` (or inject credentials via environment variables / `keystore.properties` — never commit passwords or `.jks` files).
3. Run:
   ```powershell
   .\gradlew.bat assembleRelease
   ```
   Output: `app\build\outputs\apk\release\app-release.apk` (or `app-release-unsigned.apk` if no `signingConfig` is attached yet).

---

## J. Running Tests & Common Troubleshooting

### Run Unit Tests
```powershell
.\gradlew.bat testDebugUnitTest
```

### Troubleshooting on Windows

| Issue | Fix |
|---|---|
| `SDK location not found` | Set `ANDROID_HOME` or create `local.properties` with `sdk.dir=C:\\Users\\<You>\\AppData\\Local\\Android\\Sdk`. |
| `Unsupported class file major version` or JVM error | Ensure `JAVA_HOME` points to **JDK 17** (`java -version`). Stop old daemons via `.\gradlew.bat --stop`. |
| `License for package Android SDK Platform 35 not accepted` | Run `sdkmanager --licenses` in your Android SDK `cmdline-tools\latest\bin` folder and accept all (`y`). |
| `Could not resolve ...` / Network timeout | Ensure internet access (or disable VPN/corporate proxy blocking `dl.google.com`, `repo1.maven.org`, `services.gradle.org`) and re-run with `--refresh-dependencies`. |
| `adb` not recognized | Add `%LOCALAPPDATA%\Android\Sdk\platform-tools` to your Windows `Path` environment variable. |
| TV not appearing when testing app | Confirm phone and Smart TV are on the **exact same WiFi subnet** (not guest WiFi or VPN) and grant WiFi/Nearby Devices permission when prompted. |
