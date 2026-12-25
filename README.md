# SanggarVpn

Android VPN app (`com.sanggar.vpn`) built with Kotlin, `VpnService`, Navigation Drawer, and `.sgr` config import/export.

## Struktur Penting
- `app/src/main/java/com/sanggar/vpn/MainActivity.kt`
- `app/src/main/java/com/sanggar/vpn/DrawerMenuHandler.kt`
- `app/src/main/res/layout/nav_header_sanggar.xml`
- `.github/workflows/android-debug.yml` (auto build debug APK via GitHub Actions)

## Cara Pakai di GitHub
1. Ekstrak file ZIP ini ke dalam folder root project `SanggarVpn` kamu (gabungkan/timpa file yang sama).
2. Pastikan file project Gradle lainnya (`settings.gradle.kts`, `build.gradle.kts`, `gradlew`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/layout/activity_main.xml`, dll.) juga ikut ada di folder root.
3. Push ke branch `main`:
   ```bash
   git init
   git checkout -B main
   git add .
   git commit -m "Initial SanggarVpn upload"
   git remote add origin git@github.com:sanggarp1234/SanggarVpn.git
   git push -u origin main
   ```
4. Cek tab **Actions** di GitHub untuk mengunduh `SanggarVpn-debug-apk`.
