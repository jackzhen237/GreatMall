@echo off
setlocal enabledelayedexpansion

:: 设置标题
title 即时零售前端开发服务器

echo ==============================================
echo          启动即时零售前端项目
echo ==============================================
echo 当前目录: %cd%
echo 脚本目录: %~dp0
echo.

:: 切换到脚本所在目录
cd /d "%~dp0"
echo 切换到目录: %cd%
echo.

:: 检查是否在正确的目录
if not exist "package.json" (
    echo ERROR: 未找到 package.json，请确保脚本在 frontend 目录下
    pause
    exit /b 1
)

:: 检查 Node.js 是否安装
node --version >nul 2>&1
if %errorlevel% neq 0 (
    echo ERROR: 未找到 Node.js，请先安装 Node.js
    echo 下载地址: https://nodejs.org/
    pause
    exit /b 1
)
echo Node.js 版本:
node --version
echo.

:: 检查 npm 是否安装
npm --version >nul 2>&1
if %errorlevel% neq 0 (
    echo ERROR: 未找到 npm
    pause
    exit /b 1
)

:: 检查是否安装了依赖
if not exist "node_modules" (
    echo 正在安装依赖...
    npm install
    if %errorlevel% neq 0 (
        echo ERROR: 依赖安装失败
        pause
        exit /b 1
    )
    echo 依赖安装成功
    echo.
)

:: 启动开发服务器
echo 正在启动 Vite 开发服务器...
echo 访问地址: http://localhost:3000
echo 按 Ctrl+C 停止服务
echo.
npm run dev

:: 如果到这里说明开发服务器停止了
echo.
echo 开发服务器已停止
pause