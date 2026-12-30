# 环球大富翁 (Monopoly Legends)

[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--35)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Network](https://img.shields.io/badge/Mode-Local%20%26%20LAN%20%2B%20Optional%20WebDAV-0F766E)](#隐私与权限说明)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

一款基于 Kotlin + Jetpack Compose 打造的 Android 原生大富翁游戏，支持**2–4 人人机对战 / 同屏混战**、**残局继续与五大经典残局闯关**、**同一局域网 / 手机热点多人实时直连**，并提供完整的**四通道跨机存档保存与同步**方案。

本目录已包含已签名正式版安装包 [`大富翁.apk`](大富翁.apk)（约 10.6 MB）及完整构建源码，支持 Android 7.0 及以上设备直接安装体验。

---

## 界面预览

| 首页与功能入口 | 28 格环形棋盘对局 | 经典残局闯关 |
| :---: | :---: | :---: |
| ![首页](docs/screenshots/home.png) | ![棋盘对局](docs/screenshots/game_board.png) | ![经典残局闯关](docs/screenshots/endgame_scenarios.png) |

| 多槽位未完残局续玩 | 局域网 / 热点联机大厅 | 跨机保存与同步中心 |
| :---: | :---: | :---: |
| ![未完残局](docs/screenshots/endgame_multi_slots.png) | ![联机大厅](docs/screenshots/lan_lobby.png) | ![跨机保存中心](docs/screenshots/cross_device_sync.png) |

---

## 核心特性

### 1. 28 格 8×8 环形商业棋盘与五大战术道具卡
- **六大商业街区 + 交通枢纽 + 水电公用事业**：购入无主地皮并加盖 1–4 星建筑；集齐同色街区全部地产（未抵押）后触发**街区垄断**，全街区过路费 **+50%** 且每回合享有一次**远程加盖**特权。
- **交通、水电与中央奖池**：持有 1/2/3 座交通枢纽租金分别为 ¥450 / ¥1,000 / ¥2,200；集齐电力与水务集团租金升至骰子点数 ×240；全服资产税、罚单与保释金自动汇入 14 号【中央奖池】，踩中即可独揽全部彩金。
- **五大战术道具卡（手牌上限 4 张）**：
  - 🎯 **遥控骰子**：行动前指定本回合精准前进 1–6 步。
  - 🚧 **路障卡**：在任意非禁闭格架设路障，强制拦截下一位途经者。
  - 🛡️ **免租护盾**：踩中他人高价地产时抵消一次全额过路费。
  - 💰 **财神赐福**：行动前立即从银行领取 ¥1,500 补贴。
  - 📜 **出狱许可**：处于进修禁闭时免费立即脱困。
- **资产抵押与破产清算**：支持建筑拆售、地皮抵押换取 50% 现金（抵押期免租，55% 赎回）、一键自动筹款还债及破产产权转移结算。

### 2. 三档策略人机对战与同屏混战
- 支持 **2–4 人** 同局，提供首页一键四人快速开局与自定义席位（可自由混搭真人与 AI）。
- **双骰经典 / 单骰快节奏**可选，并可自定义起始资金（¥10,000 / ¥15,000 / ¥25,000）与回合上限（25 / 40 / 60 回合或无限破产淘汰）。
- **三档策略 AI**：
  - **简单 · 谨慎散户**：保留高额现金线，较少主动加盖与使用道具卡。
  - **标准 · 稳健开发商**：评估地段回报率与风险储备，合理使用道具卡。
  - **困难 · 华尔街大亨**：精准计算垄断价值、卡位阻断对手并主动利用遥控骰与路障收割。

### 3. 残局继续与残局挑战中心
- **多槽位未完残局防覆盖归档**：任何中途退出、开新局切换或局域网断线的未完对局都会自动归档至 `unfinishedEndgames` 残局池（最多保留 20 局独立未完残局），开新局不会丢失旧残局。
- **单机调参续玩与联机续战**：任意未完残局支持一键继续、调参续玩（延长 +20 回合 / 改为无限破产淘汰 / 重设 AI 难度）、复制单局残局码，或一键挂载至局域网房间与好友联机续战；原联机对局转为单机时，远程席位自动切换为 AI 陪练。
- **终局加时继续游戏**：因回合上限或目标净值结算且场上仍有 ≥2 名未破产玩家时，结算弹窗与历史战绩均支持开启 **加时 +20 回合** 或 **破产淘汰到底**，完整保留场上全部建筑、资金与奖池。
- **五大经典残局闯关**：内置《绝境翻盘 · 虎口夺金》《交通水电 · 现金流绞杀》《双雄争霸 · 摩天决战》《读秒绝杀 · 奖池狙击》《四面楚歌 · 禁闭突围》5 关精选残局，自动记录通关徽章并支持跨机同步。
- **随机残局工坊 & 残局码即贴即玩**：支持一键推演生成「中期圈地混战 / 后期地王决战 / 逆风绝境求生」残局直接接管开玩，也可粘贴好友发来的 `DFWBAK1:` 残局码直接进入棋盘续战。

### 4. 同局域网 / 手机热点 2–4 人实时联机
- **零服务器直连**：多台手机连接同一 Wi-Fi 或任意一台开启个人热点即可开房对战，无需互联网、账号或中转服务器。
- **自动发现与手动直连双通道**：房主建房后通过 UDP 广播（端口 `39689`）被附近设备自动发现，同时支持手动输入房主 IP（TCP 端口 `39688`）直连。
- **AI 补位、残局续战与断线托管**：人数不足 4 人时房主可添加 AI 机器人补位，也可直接载入本地/跨机存档或残局开启联机续战；内置实时 Ping/Pong 延迟检测、快捷喊话气泡与客机中途断线自动切换 AI 托管。

### 5. 四通道游戏记录跨机保存与同步
所有跨机备份包（Schema v2）均带有 **SHA-256 完整性校验**，导出时自动剥离本机云端应用密码，导入前弹出校验预览并支持 **智能合并（推荐）** 与 **全量覆盖**（涵盖玩家档案、生涯统计、最近自动存档、多槽位未完残局、手动存档、历史战绩与终局快照、经典残局通关进度）：
1. **压缩跨机迁移码（`DFWBAK1:`）**：GZIP + Base64 纯文本校验码，支持全量记录或单局残局/存档独立复制，粘贴即可恢复或开玩。
2. **存档文件导出 / 导入 / 系统分享**：通过 Android 系统文件选择器（SAF）读写 `.json` 备份文件，或调用 `FileProvider` 系统分享面板直接发送。
3. **局域网双机一键直传**：同一 Wi-Fi / 热点下，新机开启接收（TCP `39690` / UDP `39691`），旧机自动扫描并一键推送即可完成同步。
4. **WebDAV / HTTP 云端跨网同步（可选）**：支持自行配置坚果云 WebDAV、Nextcloud、Alist 或自定义 HTTP `PUT/GET` 地址（含 Basic Auth）进行异地跨网上传与拉取恢复。

---

## 隐私与权限说明

本应用无广告、无统计 SDK、无内置远程服务器或账号系统；单机人机对战与残局挑战可完全离线运行。为支持局域网联机、双机直传、可选自配 WebDAV 同步与触感反馈，仅在 `AndroidManifest.xml` 中声明以下普通权限：

| 权限 | 用途说明 |
| :--- | :--- |
| `INTERNET` | 用于局域网 / 热点联机通信（TCP `39688` / UDP `39689`）、局域网双机存档直传（TCP `39690` / UDP `39691`），以及用户主动配置并触发的 WebDAV / HTTP 跨网同步 |
| `ACCESS_NETWORK_STATE` | 检测当前 Wi-Fi / 热点网络连接状态 |
| `ACCESS_WIFI_STATE` | 读取局域网本机 IP 与广播地址用于房间与同步接收端发现 |
| `CHANGE_WIFI_MULTICAST_STATE` | 在局域网内发送和接收 UDP 房间发现与直传发现广播包 |
| `VIBRATE` | 提供可选的掷骰、购地、收租与胜利触感震动反馈 |

本应用**不申请**位置权限或任何运行时存储读写权限，备份文件导入导出均通过系统文件选择器（SAF）与 `FileProvider` 安全完成。

---

## 安装与完整性校验

直接将本目录下的 [`大富翁.apk`](大富翁.apk)（Android 7.0 / API 24 及以上）发送至手机并安装即可。如需校验安装包完整性，可在当前目录执行：

```bash
shasum -a 256 -c SHA256SUMS.txt
```

预期输出：

```text
大富翁.apk: OK
```

---

## 项目结构

```text
.
├── app/
│   ├── build.gradle.kts                      # 模块构建与可选 Release 签名配置
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml           # 竖屏声明、网络与震动权限、FileProvider 与系统备份规则
│       │   ├── java/com/antigravity/monopoly/
│       │   │   ├── MainActivity.kt
│       │   │   ├── audio/                    # SoundAndHapticFeedback（程序化提示音与震动）
│       │   │   ├── data/                     # BackupModels, BackupCodec, CloudAndLanSyncService, DataRepository
│       │   │   ├── engine/                   # MonopolyBoardConfig, MonopolyEngine, MonopolyAi, EndgameScenarios
│       │   │   ├── lan/                      # LanNetworkUtils, LanProtocol, LanSessionManager
│       │   │   ├── model/                    # GameModels（棋盘、卡牌、指令与对局状态）
│       │   │   ├── ui/
│       │   │   │   ├── components/           # MonopolyBoardView（8×8 环形交互棋盘与骰子绘制）
│       │   │   │   ├── screens/              # HomeAndSetup, EndgameHub, Game, LanLobby,
│       │   │   │   │                         # SavesAndHistory, CrossDeviceSync, SettingsAndRules
│       │   │   │   └── theme/                # Theme（配色与 Material 3 主题）
│       │   │   └── viewmodel/                # MonopolyViewModel（全局状态、AI 驱动、联机与同步编排）
│       │   └── res/                          # 图标、主题、backup_rules.xml、data_extraction_rules.xml、file_provider_paths.xml
│       └── test/java/com/antigravity/monopoly/
│           ├── MonopolyEngineAndAiTest.kt    # 棋盘几何、道具卡、垄断、破产与 4-AI 完赛测试
│           ├── EndgameContinuationTest.kt    # 终局加时、预设残局、随机生成与多残局跨机合并测试
│           └── CrossDeviceSyncAndLanTest.kt  # 迁移码校验合并、双机直传、WebDAV 同步与多人联机测试
├── docs/screenshots/                         # 应用运行截图
├── gradle/wrapper/
├── keystore.properties.example               # 正式签名配置模板
├── CHANGELOG.md
├── LICENSE
├── README.md
├── SHA256SUMS.txt                            # 大富翁.apk SHA-256 校验值
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── settings.gradle.kts
└── 大富翁.apk                                # 已签名正式版安装包
```

---

## 本地构建与测试

### 环境要求
- JDK 17
- Android SDK（`compileSdk 35`、`minSdk 24`、`targetSdk 35`）
- Gradle 8.11.1（仓库已内置 `gradlew` Wrapper）

### 常用命令

```bash
# 运行全部 JVM 单元测试与联机/同步集成测试（共 12 项）
./gradlew testDebugUnitTest

# 构建 Debug 安装包
./gradlew assembleDebug

# 构建 Release 安装包（未配置 keystore.properties 时自动使用默认调试签名）
./gradlew assembleRelease
```

### 使用自定义正式密钥签名

1. 将 `keystore.properties.example` 复制为 `keystore.properties`（已被 `.gitignore` 忽略）。
2. 填入你的密钥文件路径、别名与密码：
   ```properties
   storeFile=keystore/release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=YOUR_KEY_ALIAS
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. 执行 `./gradlew assembleRelease`，输出产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
