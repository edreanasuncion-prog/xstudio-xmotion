@if "%DEBUG%"=="" @echo off
setlocal enabledelayedexpansion
set APP_HOME=%~dp0
set JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar
if defined JAVA_HOME (set JAVACMD="%JAVA_HOME%\bin\java.exe") else (set JAVACMD=java.exe)

if not exist "%JAR%" goto bootstrap
for %%A in ("%JAR%") do set JAR_SIZE=%%~zA
if !JAR_SIZE! LSS 20000 goto bootstrap

%JAVACMD% -Xmx64m -Xms64m -classpath "%JAR%" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%

:bootstrap
echo Bootstrapping official Gradle 8.9 distribution...
set BOOTSTRAP_DIR=%USERPROFILE%\.gradle\bootstrap\gradle-8.9
set GRADLE_BIN=%BOOTSTRAP_DIR%\gradle-8.9\bin\gradle.bat
if not exist "%GRADLE_BIN%" (
    if not exist "%BOOTSTRAP_DIR%" mkdir "%BOOTSTRAP_DIR%"
    powershell -NoProfile -ExecutionPolicy Bypass -Command ^
      "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' -OutFile '%BOOTSTRAP_DIR%\gradle-8.9-bin.zip'; Expand-Archive -Path '%BOOTSTRAP_DIR%\gradle-8.9-bin.zip' -DestinationPath '%BOOTSTRAP_DIR%' -Force"
)
call "%GRADLE_BIN%" -p "%APP_HOME%" %*
exit /b %ERRORLEVEL%
