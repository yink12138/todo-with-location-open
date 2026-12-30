# 顺手 · Android 位置待办提醒

## 1. 直接安装

适用于 Android 8.0 及以上的 ARM 手机。

- [下载最新 APK](https://github.com/yink12138/todo-with-location-open/raw/main/顺手-0.2.40.apk)
- [查看安装与使用说明](https://github.com/yink12138/todo-with-location-open/blob/main/顺手-安装说明.txt)

下载安装后即可使用，无需注册或配置高德 Key。

## 2. 编译环境

- JDK 17
- Android SDK 35
- Android Build Tools 35.0.0
- Git

配置好 `JAVA_HOME` 和 `ANDROID_HOME` 环境变量，项目自带 Gradle Wrapper。

## 3. 获取源码

```bash
git clone https://github.com/yink12138/todo-with-location-open.git
cd todo-with-location-open
```

## 4. 编译项目

自行编译需要申请 [高德 Android SDK Key](https://console.amap.com/)，包名为 `cn.nearby.todo.demo`。

先执行对应系统的第一条命令获取 Debug 签名 SHA-1，申请 Key 后替换 `YOUR_KEY`，再执行剩余命令。

### Windows（PowerShell）

```powershell
.\gradlew.bat :app:signingReport

$env:SHUNSHOU_AMAP_ANDROID_KEY="YOUR_KEY"
.\gradlew.bat :app:assembleDebug
```

### macOS / Linux

```bash
./gradlew :app:signingReport

export SHUNSHOU_AMAP_ANDROID_KEY="YOUR_KEY"
./gradlew :app:assembleDebug
```

编译完成后，APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 5. 安装运行

将 APK 发送到手机直接安装，或连接开启 USB 调试的手机，执行以下命令。

**Windows**

```powershell
.\gradlew.bat :app:installDebug
```

**macOS / Linux**

```bash
./gradlew :app:installDebug
```

首次启动时，请允许定位权限、通知权限及后台运行权限。
