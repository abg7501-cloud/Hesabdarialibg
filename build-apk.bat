@echo off
setlocal
where gradle >nul 2>nul || (echo Gradle 8.9 is required. Install Android Studio or Gradle 8.9.& exit /b 1)
if "%ANDROID_HOME%"=="" if "%ANDROID_SDK_ROOT%"=="" (echo Android SDK is not configured. Set ANDROID_HOME or ANDROID_SDK_ROOT.& exit /b 1)
gradle --no-daemon clean assembleDebug
if errorlevel 1 exit /b %errorlevel%
if not exist "app\build\outputs\apk\debug\app-debug.apk" (echo APK output not found.& exit /b 1)
echo APK created: app\build\outputs\apk\debug\app-debug.apk
