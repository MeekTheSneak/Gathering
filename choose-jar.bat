@echo off
rem Builds the Gathering jar you want: asks which Minecraft and which mod loader, and leaves the jar in jars\.
rem
rem   choose-jar.bat                  asks
rem   choose-jar.bat 26.3 neoforge    does not: 26.3, 1.21.1 or both, then neoforge, fabric or both
rem
rem choose-jar.sh is this for everything else. Keep the two saying the same thing.
setlocal
cd /d "%~dp0"

set "minecraft=%~1"
set "loader=%~2"
rem Run with a double click, the window would close on the last line before anybody could read it.
set "asked="

if not defined minecraft (
    set "asked=1"
    echo Which Minecraft do you play?
    echo   1^) 26.3
    echo   2^) 1.21.1
    echo   3^) both
    set /p "minecraft=Type 1, 2 or 3: "
    echo.
)
if not defined loader (
    set "asked=1"
    echo Which mod loader?
    echo   1^) NeoForge
    echo   2^) Fabric
    echo   3^) both
    set /p "loader=Type 1, 2 or 3: "
    echo.
)

set "for="
if "%minecraft%"=="1" set "for=26.3"
if "%minecraft%"=="26.3" set "for=26.3"
if "%minecraft%"=="2" set "for=1.21.1"
if "%minecraft%"=="1.21.1" set "for=1.21.1"
if "%minecraft%"=="3" set "for=both"
if /i "%minecraft%"=="both" set "for=both"
if not defined for (
    echo "%minecraft%" is not one of the choices.
    goto usage
)
set "with="
if "%loader%"=="1" set "with=neoforge"
if /i "%loader%"=="neoforge" set "with=neoforge"
if "%loader%"=="2" set "with=fabric"
if /i "%loader%"=="fabric" set "with=fabric"
if "%loader%"=="3" set "with=both"
if /i "%loader%"=="both" set "with=both"
if not defined with (
    echo "%loader%" is not one of the choices.
    goto usage
)

if not defined JAVA_HOME (
    where java >nul 2>nul
    if errorlevel 1 (
        echo Building needs Java, and there is none here. The one inside the Minecraft launcher does not count.
        echo Install Java 25 from https://adoptium.net and run this again.
        goto failed
    )
)

echo Building Gathering. The first time takes several minutes: Minecraft itself is downloaded and unpacked.
call "%~dp0gradlew.bat" --console=plain -q "-Pfor=%for%" "-Ploader=%with%" jars
if errorlevel 1 (
    echo.
    echo That did not build. What went wrong is above this line.
    goto failed
)
echo.
echo Done. Copy the jar for your Minecraft and loader into your mods folder.
if not "%with%"=="neoforge" echo On Fabric, Fabric API goes in beside it.
if defined asked pause
exit /b 0

:usage
echo Usage: choose-jar.bat [26.3 ^| 1.21.1 ^| both] [neoforge ^| fabric ^| both]

:failed
if defined asked pause
exit /b 1
