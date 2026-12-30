# 顺手 · Android MVP 0.2.8

保存有目的地的待办后自动监测，到达设定范围时提醒，完成或删除后停止。首页的「提醒设置」统一管理铃声和震动，支持自定义铃声。地图选点支持地点搜索和手动选择附近门店。

以下命令都在仓库根目录（含 `settings.gradle` 的目录）运行，项目可以放在任意路径。源码仓库不包含 APK、地图 Key、本机 SDK 路径或签名私钥。

## 标准构建（Windows / macOS / Linux）

准备 **JDK 17** 和 Android SDK，安装 Android SDK Platform 35、Build Tools 35.0.0、Platform Tools。项目自带 Gradle Wrapper，固定使用 Gradle 8.11.1 / AGP 8.9.2，不需要另装 Gradle；min SDK 26，target SDK 35。版本依据见 [AGP 官方兼容说明](https://developer.android.com/build/releases/agp-8-9-0-release-notes)。

推荐用 Android Studio 打开仓库根目录，在 SDK Manager 安装上述组件，将 Gradle JDK 设为 JDK 17，完成同步后构建或运行。Android Studio 会为当前电脑生成 `local.properties`，该文件已忽略。

命令行构建时，先将 `JAVA_HOME` 指向本机 JDK 17 根目录，将 `ANDROID_HOME` 指向 Android SDK 根目录；也可在 `local.properties` 中设置 `sdk.dir`（Windows 路径建议使用 `/`）。这些路径由开发者在各自电脑配置。

Windows PowerShell：

```powershell
.\gradlew.bat :app:assembleDebug
```

macOS / Linux：

```sh
sh ./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。首次构建需要访问 Gradle 分发站点、Google Maven 和 Maven Central；此包由本机调试证书签名。命令及产物规则见 [Android 官方构建说明](https://developer.android.com/build/building-cmdline)。

仅使用 Android 命令行工具时，可通过 SDK Manager 安装组件并按提示接受许可：

```sh
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
sdkmanager --licenses
```

## Windows 补充脚本

现有 PowerShell 构建和模拟器辅助脚本要求 **PowerShell 7**。它们依次读取显式 `-JavaPath` / `-SdkPath`、`JAVA_HOME` / `ANDROID_HOME`（兼容旧 `ANDROID_SDK_ROOT`）、SDK 的 `local.properties` 及常见 SDK 安装位置 / PATH。找不到依赖时会提示配置方法，不再绑定某台电脑。

轻量构建脚本保持已验证的 SDK 33 / Build Tools 33.0.2 工具链，声明 target SDK 35。它适合已有该工具链的开发者；完整开发优先使用上面的标准 Gradle 构建。

```powershell
# 仅此补充构建需要这两个额外组件；可在 SDK Manager 中安装
sdkmanager "platforms;android-33" "build-tools;33.0.2"
pwsh -NoProfile -File .\build-demo.ps1
```

产物：`build-offline/nearby-todo-mvp-0.2.8.apk`，版本号自动读取 `app/build.gradle`。依赖首次从 Maven Central 下载，之后复用 `build-offline/deps` 缓存；这不是首次运行即可断网构建。调试证书保存在忽略的构建目录，需保留才能继续覆盖安装同一签名的旧包。

有自定义安装位置时可显式传参，参数指向目录根部：

```powershell
pwsh -File .\build-demo.ps1 -SdkPath $env:ANDROID_HOME -JavaPath $env:JAVA_HOME
```

## 安装与地图 Key

连接已开启 USB 调试的手机或启动模拟器，把 SDK 的 `platform-tools` 加入 PATH。先运行 `adb devices` 查设备序列号，再安装构建产物：

```sh
adb -s <设备序列号> install -r app/build/outputs/apk/debug/app-debug.apk
```

使用补充脚本时，将 APK 路径替换为 `build-offline/` 中的产物。覆盖安装要求包名和签名一致；换电脑或切换构建方式时，应先确认签名，不要为了安装直接卸载有待办的旧应用。

无需 Key 即可使用系统“当前位置”创建固定目标。搜索地点 / 查找附近门店时，在应用“地图配置与联调信息”中保存自己申请的 **高德 Android SDK Key** 并主动同意服务。包名固定为 `cn.nearby.todo.demo`，SHA1 必须采用自己实际 APK 的签名，不能照抄其他开发者的指纹。

标准 Gradle 的签名指纹可运行 `gradlew.bat :app:signingReport`（macOS / Linux：`sh ./gradlew :app:signingReport`），也可从应用内复制；补充构建脚本结束时会输出证书指纹。Key 在应用内填写，不写入源码。详见[地图配置](docs/使用与地图API.md)及[高德官方申请步骤](https://lbs.amap.com/api/android-location-sdk/guide/create-project/get-key)。

## 测试

纯 Java 规则检查不需要 SDK、设备或地图 Key，只需要 JDK 17 和 PowerShell 7：

```powershell
pwsh -NoProfile -File ./test-rules.ps1
```

Windows 自动模拟需另装 Emulator，在 Android Studio Device Manager 创建 **API 33、名称为 `NearbyTodoTest` 的专用 AVD**，再执行：

```powershell
pwsh -NoProfile -File .\simulate.ps1 Test
```

也可双击 `simulate.cmd`。此入口先构建测试包，验证存储、受控位置、后台通知和任务完成，最后恢复普通 APK。**自动测试会重置专用模拟器内本应用的数据与地图配置。** 自定义 AVD 目录可设置 `ANDROID_AVD_HOME` 或传 `-AvdHome`；本机 `simulator.local.json` 不提交。手动路线见[电脑模拟测试](docs/电脑模拟测试.md)。

已有模拟器时，`test-android.ps1 -Serial emulator-5554` 可单独执行集成测试，但结束保留测试包；交付前重新普通构建。配置了有效 Key 的专用 AVD 可另跑 `test-amap.ps1`，流程与边界见[高德补测](docs/高德补测.md)。普通 APK 不含 Instrumentation 测试入口。

固定地点走测：新建“使用当前位置”待办，保存并开启位置提醒；已在范围内时不会立即响，取得两次 450 米外的有效位置后返回 300 米内检查提醒。系统接受提醒通知后，事项自动移入已完成，后续再次到访不再提醒。关闭铃声和震动不会改变完成状态。

测试结果与实际覆盖范围见[验证记录](docs/验证记录.md)。模拟器不能替代真实经过、厂商后台限制、长息屏和耗电验证。

## 代码与对接

- `app/src/main/java/`：系统定位、规则、持久化、地图搜索及持续提醒。
- `app/src/main/assets/app.html`：新建 / 编辑与任务列表联调界面。
- `tests/`：Java 规则检查及专用 Android 测试入口。
- `scripts/environment.ps1`：辅助脚本共用的 SDK / JDK 查找逻辑。
- `docs/`：[B 接口说明](docs/B-接口说明.md)、[单条待办提醒](docs/单条待办提醒.md)、[选店与调用说明](docs/附近功能优化建议.md)。
