# RAISSA EQUALIZER — Android TV & Mobile APK Build Instructions

**Application Name:** RAISSA EQUALIZER  
**Developer:** RAISSA RAJ PARWAR  
**Version:** 1.0  

## Building the APK in Android Studio
1. Open this project root in **Android Studio** (AGP 9.1+, JDK 17/21).
2. Let Gradle sync automatically.
3. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)** (or **Generate Signed Bundle / APK** for release).
4. Output APK location:
   - Debug: `app/build/outputs/apk/debug/app-debug.apk`
   - Release: `app/build/outputs/apk/release/app-release.apk`

## Building from Command Line
```bash
gradle :app:assembleDebug
```

## Installing & Testing on Android TV with Physical Remote
```bash
adb connect <ANDROID_TV_IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
- **D-Pad UP / DOWN:** Move focus between menu cards, switches, buttons, and sliders.
- **D-Pad LEFT / RIGHT:** Decrease / increase the focused slider value (hold for 4x speed).
- **OK / ENTER:** Select menu, toggle switch, or reset focused slider to default.
- **BACK:** Return from any module screen back to Home.
