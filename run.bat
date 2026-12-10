@echo off
REM Compile and start the AISC Club Manager GUI on Windows.
REM Connection details are read from PG* environment variables or local defaults.
REM   run.bat              start the GUI home screen
REM   run.bat --cli        start the text menu
REM   run.bat --selftest   run the automated JDBC checks
cd /d "%~dp0"
if not exist bin mkdir bin
javac -encoding UTF-8 -d bin -cp "lib/*" src/aisc/*.java src/ManagementScreens/*.java || exit /b 1
java -cp "bin;lib/*" aisc.Main %*
