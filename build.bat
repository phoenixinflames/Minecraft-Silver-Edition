@echo off
rem Builds the game into build\classes using Java 8.
setlocal
cd /d "%~dp0"
if "%JDK8%"=="" set "JDK8=C:\Program Files\Eclipse Adoptium\jdk-8.0.514.1-hotspot"
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
rem Quoted, so the game folder may have spaces in its path
setlocal enabledelayedexpansion
(for /r src %%f in (*.java) do (set "p=%%f" & echo "!p:\=/!")) > build\sources.txt
endlocal
"%JDK8%\bin\javac" -nowarn -encoding UTF-8 -source 1.8 -target 1.8 -J-Xmx2G -Xmaxerrs 100000 -cp "lib\*" -d build\classes @build\sources.txt 2> build\javac.log
if errorlevel 1 (
  echo BUILD FAILED - see build\javac.log
  exit /b 1
)
rem Marks a finished build, so run.bat rebuilds if one was cut off part way
echo ok> build\classes\build.ok
echo BUILD OK
