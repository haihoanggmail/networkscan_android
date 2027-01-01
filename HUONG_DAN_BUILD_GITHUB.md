# Build APK bang GitHub Actions (khong can cai gi tren may)

1. Tao repo moi tren github.com (Private cung duoc).
2. Giai nen zip, upload TOAN BO noi dung len repo (keo tha vao trang repo, hoac `git add . && git commit && git push`).
   Luu y: phai co thu muc an `.github/workflows/build-apk.yml` va `gradle/wrapper/gradle-wrapper.jar`.
3. Vao tab **Actions** -> **Build Android APK** -> **Run workflow** (hoac no tu chay khi push len main/master).
4. Doi 8-15 phut. Xong, bam vao lan chay -> keo xuong **Artifacts** -> tai `hachihi-scanner-apks` (zip chua `*-debug.apk`, `*-release.apk`, SHA256SUMS.txt).
5. Giai nen, chep `*-debug.apk` sang dien thoai de cai.

Phat hanh: tao tag `v5.0.17` -> workflow tu dong dua APK len GitHub Releases
(can secret RELEASE_KEYSTORE_BASE64, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD).
Neu build loi: tai artifact `build-error-reports` hoac copy dong do trong log gui cho dev.
