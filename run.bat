@echo off
rem Launches the game. Usage: run.bat [YourName]
setlocal
cd /d "%~dp0"
if "%JDK8%"=="" set "JDK8=C:\Program Files\Eclipse Adoptium\jdk-8.0.514.1-hotspot"
rem MCPLUS_JAVA picks another Java install, MCPLUS_GC another garbage collector.
rem Default: the first of Java 21 (..\java\jdk-21*), Java 17, Java 8. 21 and 17 use ZGC (no garbage-collection
rem stutter: pauses under 1 ms instead of up to 12), Java 8 uses G1. The game is compiled for Java 8 and runs on all.
if "%JDK17%"=="" set "JDK17=C:\Program Files\Java\jdk-17"
if "%MCPLUS_JAVA%"=="" for /d %%d in ("..\java\jdk-21*") do if exist "%%~fd\bin\java.exe" (
    set "MCPLUS_JAVA=%%~fd"
    if "%MCPLUS_GC%"=="" set "MCPLUS_GC=-XX:+UseZGC -XX:+ZGenerational"
)
if "%MCPLUS_JAVA%"=="" if exist "%JDK17%\bin\java.exe" (
    set "MCPLUS_JAVA=%JDK17%"
    if "%MCPLUS_GC%"=="" set "MCPLUS_GC=-XX:+UseZGC"
)
if "%MCPLUS_JAVA%"=="" set "MCPLUS_JAVA=%JDK8%"
if "%MCPLUS_GC%"=="" set "MCPLUS_GC=-XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:+ParallelRefProcEnabled"
if not exist build\classes\build.ok call build.bat || exit /b 1
if not exist run mkdir run
if not exist run\assets\sounds.json python tools\fetch_assets.py run\assets tools\1.6.4.json
set "NAME=%~1"
if "%NAME%"=="" set "NAME=Player"
cd run
"%MCPLUS_JAVA%\bin\java" -Xms1G -Xmx4G %MCPLUS_GC% -XX:+DisableExplicitGC -Djava.library.path=..\natives -cp "..\build\classes;..\resources;..\lib\*" %MCPLUS_JVM% net.minecraft.client.main.Main --username "%NAME%" --version 1.6.4-plus --gameDir . --assetsDir assets
