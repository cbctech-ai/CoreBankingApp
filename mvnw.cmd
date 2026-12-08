@echo off
REM Runs Maven for this project. Uses MAVEN_HOME if set, otherwise the Maven bundled with the
REM Temenos developer package next to this folder. Needs JDK 21+ (set JAVA_HOME to it).
setlocal
if "%MAVEN_HOME%"=="" set "MAVEN_HOME=%~dp0..\Temenos\maven\apache-maven"
if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
  echo Maven not found. Install Maven 3.9+ and set MAVEN_HOME.
  exit /b 1
)
if not "%JAVA_HOME%"=="" if exist "%JAVA_HOME%\bin\java.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do set "JV=%%~v"
for /f "delims=." %%m in ("%JV%") do set "JMAJOR=%%m"
if "%JMAJOR%"=="" (
  echo Java not found. Install JDK 21 or later and set JAVA_HOME.
  exit /b 1
)
if %JMAJOR% LSS 21 (
  echo Java %JV% found. This app needs JDK 21 or later. Install it and set JAVA_HOME.
  echo Note: the JDK inside Temenos\java is Java 11 and is too old.
  exit /b 1
)
call "%MAVEN_HOME%\bin\mvn.cmd" %*
