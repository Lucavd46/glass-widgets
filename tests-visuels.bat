@echo off
rem Tests visuels et automatisés ADB (captures + rapport). Ajoutez -Redemarrage pour tester après reboot.
chcp 65001 >nul
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\windows\tests-visuels.ps1" %*
pause
