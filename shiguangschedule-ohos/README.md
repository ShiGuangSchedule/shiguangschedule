# shiguangschedule-ohos

拾光课程表的鸿蒙工程，基于 CPF-KMP-CMP 适配版构建。

## 环境

- JDK 21+
- DevEco Studio 6.1.1+（含 `hvigorw`、OHOS SDK）
- `hvigorw` 在 PATH，或设置 `DevEco Studio` 环境变量
- Maven 仓库：`https://maven.eazytec-cloud.com/nexus/repository/maven-public/`

## 构建

```bash
# 1. K/N 产物（在 shiguangschedule-ohos 目录）
./gradlew publishDebugBinariesToHarmonyApp
# 或 ./gradlew publishReleaseBinariesToHarmonyApp

# 2. HAP（在 harmonyApp 目录）
hvigorw --mode module -p product=default -p module=entry@arm64 -p buildMode=release assembleHap
hvigorw --mode module -p product=default -p module=entry@x86 -p buildMode=release assembleHap
hvigorw --mode module -p product=default -p module=entry@default -p buildMode=debug assembleHap

# 3. App Pack（上架用）
hvigorw -p product=default -p buildMode=release assembleApp
```

产物位于 `harmonyApp/entry/build/default/outputs/<target>/`，命名格式：

```text
shiguangschedule-v<versionName>-ohos-<universal|arm64|x86>-<debug|release>[-unsigned].hap
```

`arm64` / `x86` 为单架构包，`default`（`universal`）为双架构包；`-unsigned` 为未签名包，安装请用不带该后缀的文件。

## 结构

- `src/ohosMain/kotlin`：平台实现（CMP 启动、语言、存储、AKInterop）
- `../shared/src/commonMain/kotlin`：共享源码
- `thirdparty/`：配置阶段自动 clone（kgit、MaterialKolor）
- `harmonyApp/`：鸿蒙壳工程（ArkTS + C/NAPI 桥接 + Hvigor 配置）
