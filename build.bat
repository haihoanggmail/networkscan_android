@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title HACHIHI Network Scanner - Build APK

rem ============================================================
rem  build.bat - 1 click tao file .apk de cai len dien thoai
rem    build.bat            -> APK debug (cai truc tiep duoc)
rem    build.bat release    -> APK release (thu nho, ky bang debug.keystore)
rem ============================================================

set "MODE=debug"
if /i "%~1"=="release" set "MODE=release"

echo.
echo ==============================================
echo   HACHIHI Network Scanner - Build APK (%MODE%)
echo ==============================================
echo.

rem ---------- 1. Tim Java 17+ ----------
set "JAVA_OK="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_OK=1"

if not defined JAVA_OK (
  for %%D in (
    "%ProgramFiles%\Android\Android Studio\jbr"
    "%ProgramFiles%\Android\Android Studio Preview\jbr"
    "%LOCALAPPDATA%\Programs\Android Studio\jbr"
  ) do (
    if not defined JAVA_OK if exist "%%~D\bin\java.exe" (
      set "JAVA_HOME=%%~D"
      set "JAVA_OK=1"
    )
  )
)
if not defined JAVA_OK (
  for %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-17*" "%ProgramFiles%\Java\jdk-17*" "%ProgramFiles%\Microsoft\jdk-17*" "%ProgramFiles%\Eclipse Adoptium\jdk-2*" "%ProgramFiles%\Java\jdk-2*") do (
    if not defined JAVA_OK if exist "%%~D\bin\java.exe" (
      set "JAVA_HOME=%%~D"
      set "JAVA_OK=1"
    )
  )
)
if defined JAVA_OK (
  set "PATH=%JAVA_HOME%\bin;%PATH%"
) else (
  where java >nul 2>nul
  if errorlevel 1 (
    echo [LOI] Khong tim thay Java. Can JDK 17 tro len.
    echo       Cach de nhat: cai Android Studio ^(da kem JDK^):
    echo         https://developer.android.com/studio
    echo       Hoac cai JDK 17: https://adoptium.net/temurin/releases/?version=17
    goto :fail
  )
)

java -version 2>&1 | findstr /r /c:"version \"1[7-9]" /c:"version \"2[0-9]" >nul
if errorlevel 1 (
  echo [LOI] Java hien tai khong phai ban 17 tro len:
  java -version
  echo       Hay cai JDK 17 hoac Android Studio roi chay lai.
  goto :fail
)
echo [OK] Java:
java -version 2>&1 | findstr /i "version"

rem ---------- 2. Tim Android SDK ----------
set "SDK="
if defined ANDROID_HOME if exist "%ANDROID_HOME%\platforms" set "SDK=%ANDROID_HOME%"
if not defined SDK if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\platforms" set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK if exist "%LOCALAPPDATA%\Android\Sdk\platforms" set "SDK=%LOCALAPPDATA%\Android\Sdk"

if exist local.properties (
  findstr /b /c:"sdk.dir" local.properties >nul 2>nul
  if not errorlevel 1 (
    echo [OK] local.properties da co san sdk.dir.
    goto :sdk_done
  )
)
if not defined SDK (
  echo [LOI] Khong tim thay Android SDK.
  echo       Cai Android Studio ^(https://developer.android.com/studio^), mo 1 lan
  echo       de no tai SDK ^(Platform 36 + Build-Tools^), sau do chay lai file nay.
  echo       Hoac dat bien moi truong ANDROID_HOME tro toi thu muc SDK.
  goto :fail
)
set "SDK_ESC=!SDK:\=\\!"
set "SDK_ESC=!SDK_ESC::=\:!"
>local.properties echo sdk.dir=!SDK_ESC!
echo [OK] Android SDK: !SDK!
:sdk_done

rem ---------- 3. Tao debug.keystore neu chua co ----------
if not exist debug.keystore (
  echo [..] Tao debug.keystore ^(chi lam 1 lan^)...
  keytool -genkeypair -keystore debug.keystore -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US" >nul 2>nul
  if errorlevel 1 (
    echo [LOI] Khong tao duoc debug.keystore ^(keytool loi^).
    goto :fail
  )
  echo [OK] Da tao debug.keystore
)

rem ---------- 4. Build ----------
if /i "%MODE%"=="release" (set "TASK=:app:assembleRelease") else (set "TASK=:app:assembleDebug")
echo.
echo [..] Dang build %TASK% - lan dau co the mat 5-15 phut vi phai tai Gradle va thu vien...
echo.
call gradlew.bat %TASK% --no-daemon --console=plain
if errorlevel 1 (
  echo.
  echo [LOI] Build that bai. Xem thong bao loi o tren.
  echo       Loi hay gap: thieu Platform 36 / Build-Tools trong SDK Manager,
  echo       hoac mang chan dich vu services.gradle.org / dl.google.com.
  goto :fail
)

rem ---------- 5. Lay file APK ----------
set "APK="
for /r "app\build\outputs\apk\%MODE%" %%F in (*.apk) do set "APK=%%F"
if not defined APK (
  echo [LOI] Build xong nhung khong thay file .apk trong app\build\outputs\apk\%MODE%
  goto :fail
)

set "VER=unknown"
for /f "tokens=2 delims==" %%V in ('findstr /c:"versionName" app\build.gradle.kts') do (
  set "VER=%%V"
)
set "VER=!VER: =!"
set "VER=!VER:"=!"

if not exist output mkdir output
set "OUT=output\HachihiNetworkScanner-!VER!-%MODE%.apk"
copy /y "!APK!" "!OUT!" >nul

echo.
echo ==============================================
echo   THANH CONG!
echo   File APK: %~dp0!OUT!
echo ==============================================
echo.
echo Cai len dien thoai:
echo   Cach 1: chep file .apk sang dien thoai ^(cap USB / Zalo / Drive^), mo file,
echo           cho phep "Cai ung dung khong ro nguon goc" neu may hoi.
echo   Cach 2: bat USB debugging, cam cap, chay:
echo           adb install -r "!OUT!"
echo.
explorer "%~dp0output"
pause
exit /b 0

:fail
echo.
pause
exit /b 1
