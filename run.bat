@echo off
REM Builds and starts the Core Banking App on http://localhost:8080
cd /d "%~dp0"
call mvnw.cmd -q spring-boot:run
