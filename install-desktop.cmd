@echo off
rem Builds the desktop app (talking to the hosted server) and installs it to
rem %LOCALAPPDATA%\Programs\Buffer, then makes sure there's a "Buffer" shortcut on the desktop.
rem See "Apps" in server\deploy\README.md.
setlocal
cd /d "%~dp0"

echo Building Buffer and installing it on this PC...
call "%~dp0gradlew.bat" :desktop:installDesktop -q
if errorlevel 1 (
    echo.
    echo Install failed. If it couldn't delete or replace a file, close Buffer and try again.
    pause
    exit /b 1
)

rem The desktop folder can be moved (e.g. into OneDrive), so ask Windows where it is
powershell -NoProfile -Command ^
    "$s = (New-Object -ComObject WScript.Shell).CreateShortcut([Environment]::GetFolderPath('Desktop') + '\Buffer.lnk');" ^
    "$s.TargetPath = \"$env:LOCALAPPDATA\Programs\Buffer\Buffer.exe\";" ^
    "$s.WorkingDirectory = \"$env:LOCALAPPDATA\Programs\Buffer\";" ^
    "$s.Save()"

echo.
echo Installed Buffer. Open it from the "Buffer" shortcut on the desktop.
pause
