@echo off
rem Builds the release app and installs it on the phone over wireless debugging (or USB), keeping
rem its data. The phone has to be paired once first: see "Apps" in server\deploy\README.md.
setlocal
cd /d "%~dp0"

echo Building Buffer and installing it on the phone...
call "%~dp0gradlew.bat" :android:installRelease -q
if errorlevel 1 (
    echo.
    echo Install failed. If it says "No connected devices", turn on Wireless debugging on the phone
    echo ^(Settings ^> Developer options^), make sure it's on the same Wi-Fi as this PC, and try again.
    pause
    exit /b 1
)

echo.
echo Installed Buffer on the phone.
pause
