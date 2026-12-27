@echo off
rem FireCRM - Full build and Windows package creation (EXE/MSI)
rem Requirements: JDK 21+ (includes jpackage), Maven 3.9+,
rem               WiX Toolset 3.x is needed only for .exe output.
cd /d %~dp0

echo == Step 1: Building executable JAR ==
call mvn -q clean package -DskipTests
if errorlevel 1 (
    echo Build failed. Check the Maven output above.
    pause
    exit /b 1
)

echo == Step 2: Creating Windows package with jpackage ==
set JAR=target\FireCRM.jar
set ICON=src\main\resources\img\logo.png

where wix >nul 2>nul
if %errorlevel%==0 (
    echo WiX found: building EXE installer...
    jpackage --input target --name FireCRM --main-jar FireCRM.jar --icon %ICON% --type exe --win-menu --win-shortcut --win-dir-chooser --app-version 1.0 --vendor "FireCRM" --dest dist
    if errorlevel 1 goto msi
    goto done
) else (
    :msi
    echo WiX not found: trying MSI package...
    jpackage --input target --name FireCRM --main-jar FireCRM.jar --icon %ICON% --type msi --win-menu --win-shortcut --app-version 1.0 --vendor "FireCRM" --dest dist
    if errorlevel 1 (
        echo MSI build failed: creating standalone app-image folder...
        jpackage --input target --name FireCRM --main-jar FireCRM.jar --icon %ICON% --type app-image --app-version 1.0 --vendor "FireCRM" --dest dist
    )
)

:done
if exist dist (
    echo == Package created in the dist folder ==
    dir dist
) else (
    echo Windows package build failed. You can still run the app with run.bat.
)
pause
