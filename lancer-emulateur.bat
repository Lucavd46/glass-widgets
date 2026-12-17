@echo off
rem Démarre l'émulateur Android Studio, installe et lance GLASS Widgets.
chcp 65001 >nul
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\windows\lancer-emulateur.ps1" %*
pause
