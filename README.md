# 顺手 · Android 位置待办提醒

## 1. 直接安装

适用于 Android 8.0 及以上的 ARM 手机。

- [下载最新 APK](https://github.com/yink12138/todo-with-location-open/raw/main/顺手-0.2.40.apk)
- [查看安装与使用说明](https://github.com/yink12138/todo-with-location-open/blob/main/顺手-安装说明.txt)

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

本仓库提供的 APK 内置高德测试 Key，仅供测试，不适合大规模使用。直接安装无需自行申请或配置 Key。如果需要使用自己的API KEY，请按照以下步骤申请与使用

### 申请高德 Android API Key

1. 在项目根目录运行 `.\gradlew.bat :app:signingReport`（Windows）或 `./gradlew :app:signingReport`（macOS / Linux），复制 `Variant: debug` 下的 `SHA1`。
2. 注册并登录[高德开放平台](https://console.amap.com/)，在「应用管理 → 我的应用」中创建应用。
3. 点击「添加新 Key」，填写名称，选择「Android 平台 SDK」。在 Package 中填写 `cn.nearby.todo.demo`，将第 1 步复制的 SHA1 填入「调试版安全码」。发布版请填写发布签名的 SHA1，详见[高德官方教程](https://lbs.amap.com/api/android-location-sdk/guide/create-project/get-key/)。
4. 提交后，复制生成的 Key，替换下方对应系统命令中的 `YOUR_KEY`。

### Windows（PowerShell）

```powershell
$env:SHUNSHOU_AMAP_ANDROID_KEY="YOUR_KEY"
.\gradlew.bat :app:assembleDebug
```

### macOS / Linux

```bash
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
