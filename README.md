# 柏芸记账 (Tally)

一款坚持 **「本地优先（Local-First）」** 的 Android 原生个人与多人财务管理应用。  
采用 **Kotlin + Java** 混合开发，深度融合 **Jetpack Compose + Miuix 澎湃风格双主题引擎**、**本地离线向量推理自动记账**、**多模态 AI 智能记账** 以及 **免账号端到端加密（E2EE）AA 多人协同记账**。

- **开源仓库**：[https://github.com/cypressincloud/Tally](https://github.com/cypressincloud/Tally)
- **辅助软件（Shizuku）**：[123 网盘链接](https://www.123pan.com/s/Ih5uVv-nYapd.html)
- **作者主页**：酷安 `@柏芸` ｜ B站 `@路过的柏芸`

---

## 核心特性

### 1. Miuix 澎湃风格视觉、一镜到底动效与桌面小组件
- **Miuix 视觉与实时 GPU 毛玻璃**：基于 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) 与 [chrisbanes/haze](https://github.com/chrisbanes/haze) 深度定制；支持独立配置**日间 / 夜间双壁纸**（单壁纸自动锁定对应明暗模式），在 Android 12+ 上由 `RenderNode + RenderEffect` 实时采样底层壁纸呈现 GPU 高斯模糊质感。
- **HyperOS 风格共享元素转场**：支持记账页点击日期**同页一镜到底展开当日详情**（月份大标题下滑让位、日历日期数字飞入拼接、汇总卡与列表同步上滑并滚转数值），以及全模块账单/资产/大件卡片的**共享容器圆角展开与收回动画**。
- **桌面交互小组件**：内置「今日可花 + 快捷记一笔」「本月预算环形进度」「收支全景」「信用还贷 / 续费倒计时」四套桌面组件，适配磨砂玻璃质感与桌面网格对齐。
- **细节与交互打磨**：支持纯黑 OLED 暗黑模式、Android 12+ 莫奈动态取色、等宽财务数字（`tnum`）、按控件细分（导航栏、日历、分段标签、选择器、开关等）的清脆线性马达触感反馈，以及隐藏标题栏设置入口的「极简模式」。

### 2. 三态手势日历、场景标签与财务体检报告
- **三态手势交互**：支持「周历 / 标准月历 / 拉伸月历」三阶段跟手滑动折叠与展开，集成 `lunar-java` 农历、干支纪年与节假日显示，支持年月视图与同页当日详情平滑过渡。
- **多维度视图与 `#场景标签`**：支持按日/月查看收入、支出、结余及加班工时/薪资（可一键隐藏加班元素），支持二级分类、`#场景标签` 跨分类专题汇总（设置内支持集中新增、批量重命名与清理）、账单照片备注与撤回保护。
- **财务体检报告**：统计模块内置月度 / 年度财务体检报告，支持左右手势切换周期与一键导出长图分享（可在设置中按需隐藏）。

### 3. 多账本与 AA 多人端到端加密记账
- **独立多账本管理**：开启「多账本」后，长按底部导航栏「记账」图标即可随时切换或管理账本；普通账本支持自定义名称、描述及是否计入虚拟「总账本」汇总。
- **AA 账本专属闭环**：
  - AA 账本强制不计入个人「总账本」，避免多人旅行/合租垫付流水干扰个人收支统计。
  - 支持 **均摊 / 按金额 / 按权重** 三种分摊方式，内部统一以「分」为单位进行整数运算并自动分配余数，零精度误差。
  - 按当前设备认领的成员视角自动区分 **「我买单（绿色应收）」「我参与（橙红应付）」「未参与」**，支持一键计算最少转账次数的最优清账方案，并可一键将净额结转入个人账本。
- **免账号端到端加密（E2EE）云同步**：
  - 无需注册账号，房间成员与账单在客户端经 **AES-256-GCM** 加密后再同步至云端；解密密钥仅附带在邀请链接 URL 锚点（`#k=`）与二维码中，不经过服务器，服务端仅中转和暂存密文（连续 90 天无活动自动回收）。
  - 一码双用：好友使用微信/浏览器扫码即可免装 App 实时只读查看账单与应付金额；已安装 App 可在「多账本 → 加入 AA」中粘贴口令或从相册识码，认领已有成员视角或新建昵称共同记账。
- **自动化接管与 AI 批量导入**：
  - 在 AA 账本内开启「接管自动/静默记账」后，常规记账、控制中心磁贴及小爱/无障碍半静默弹窗会自动预选该 AA 账本（按默认自己买单 + 全员均摊入账），记账页顶栏也会出现快捷进入该 AA 账本的群组按钮。
  - 支持在 AA 账本内通过 AI 识别聊天记录或账单截图，按日期自动归组并附带总金额备注一键批量导入。

### 4. 本地离线向量推理、自定义无障碍规则与防重复保护
- **无障碍自动记账与规则管理（全程本地离线）**：
  - 监听指定消费应用的界面文本节点，结合内置 **ONNX Runtime + `BAAI/bge-small-zh-v1.5`** 中文文本向量模型与本地关键词规则引擎，无需联网即可自动识别金额、商户与账单分类，并自动匹配关联资产账户。
  - 新增 **「无障碍规则管理」**：支持自定义指定应用与页面的触发条件、可视化点选节点抓取（锚点定位 / 智能主金额 / 智能时间 / 节点 ID / 全文正则）以及 JSON 规则集导入导出；内置默认规则集兜底，并在日志中支持按应用筛选节点快照。
  - 兼容控制中心「快捷磁贴」记账与澎湃小爱/支付界面半静默接管。
  - **微信兼容性说明**：微信自 **8.0.81** 版本起对 Android 无障碍服务读取界面节点加上了限制，该版本及之后可能无法通过无障碍自动识别微信支付页面；如需在微信端使用自动记账，建议使用微信 8.0.81 以前版本，或搭配控制中心「快捷磁贴」/ AI 截图识账 / 账单导入使用。
- **防重复记账保护与历史清理**：
  - 实时拦截跨通道（无障碍 / 小爱 / 手动）短时间内产生的重复账单，并提供「防重复记账与清理」页面扫描和一键清理历史重复账单。
- **多模态 AI 记账助手**：
  - 支持所有兼容 OpenAI 接口的模型服务（通义千问、DeepSeek、Kimi、豆包、智谱、Longcat 等），可分别为 **文本 / 视觉 / 音频** 配置独立模型与多组预设。
  - 支持自然语言描述、拍照/相册截图、语音输入三种方式识账，支持系统「分享」面板直接发送账单截图识账，以及自定义 AI 分类规则与系统提示词。

### 5. 资产、大件、预算与全链路数据安全
- **资产、大件与信用负债体系**：
  - 支持现金、银行卡、信用账户（账单日 / 还款日提醒与一键还款）、理财、负债、借出、分期及**待报销追踪**；支持自定义 iconfont SVG 矢量图标（原生 Miuix 实时预览弹窗）与自动资产规则。
  - 资产页支持左右滑动切换 **「我的资产 / 我的大件」**，支持记账时同步加入大件并自动计算服役中 / 已退役的日均成本。
- **预算与周期规划**：支持月度总预算与分类预算进度条、储蓄目标跟踪（支持左右手势切换）、周期记账、自动续费到期提醒、多币种汇率换算。
- **多渠道备份与安全**：
  - 本地导出/导入 **ZIP / CSV / Excel**，支持导入「钱迹」「蜜蜂记账」「一木记账」「咔皮记账」「小青账」「飞鸭记账」「Verifin」「小米钱包」「微信账单」「支付宝账单」等第三方账单。
  - 支持 **WebDAV 自动云备份**（坚果云、Teracloud、Box 等），记账与资产/分类/标签变更后后台静默增量上传；支持照片备注纯本地目录备份。
  - 支持系统生物识别（指纹/面容）应用锁与「演示数据」沙盒模式；所有个人数据默认本地存储，**零广告、零统计追踪 SDK**。

---

## 功能默认状态与权限说明

### 默认开关状态
| 模块 | 默认状态说明 |
| :--- | :--- |
| 多账本与 AA 同步 | 「多账本」默认关闭；「AA 接管自动/静默记账」默认关闭 |
| 自动记账与防重 | 「开启屏幕自动记账」关闭；「开启资产功能」开启；「开启自动资产」关闭；「实时防重复记账保护」开启 |
| 分类与界面 | 「开启二级分类」关闭；记账页默认显示「结余」；「隐藏加班」「隐藏财务体检报告」「备注单行显示」均默认关闭 |
| 预算、周期与币种 | 「预算管理」「周期记账」「自动续费」「开启货币单位（默认 ￥）」均默认关闭 |
| 备份与 AI | 「照片备份」「WebDAV 自动同步」「启用 AI 记账」均默认关闭，需用户主动配置后启用 |
| 主题与安全 | 主题默认「跟随系统」；「振动」默认开启；「极简模式」「生物识别锁」「演示数据」默认关闭 |

> **隐藏彩蛋**：在「关于 → 用户须知」页面长按「项目简介」卡片，可取消激活高级设置。

### 权限用途清单
- **无障碍服务**：读取已勾选消费应用的界面文本节点以触发自动记账（屏幕文本仅在本地处理，绝不上传）。
- **悬浮窗**：用于自动记账与快捷磁贴记账时的确认弹窗交互及后台保活。
- **通知与前台服务 / 自启动**：用于自动记账进程保活、实时状态提示及自动续费/周期记账提醒。
- **网络访问**：仅在用户主动启用 WebDAV 云备份、云端 AI 记账或 AA 多人同步时使用。
- **相机与存储 / 相册**：用于账单拍照备注、AI 截图/拍照识账、本地备份导出及相册识别 AA 邀请二维码。
- **麦克风录音**：仅在主动使用 AI 语音记账时录制音频并发送至用户配置的语音识别接口。
- **已安装应用列表查询**：仅用于在「记账助手设置」中展示本机应用供用户勾选监听对象，绝不上传。
- **生物识别**：仅在开启应用锁时调用系统指纹/面容验证接口，不读取或存储生物特征数据。

---

## AA 多人同步服务端部署与配置（可选）

AA 多人同步服务端模板位于仓库 [`aa-sync-worker/`](./aa-sync-worker) 目录，基于 **Cloudflare Workers + SQLite Durable Objects**，个人免费额度即可满足日常多人出行与合租记账。

### 1. 部署 Cloudflare Worker
```bash
cd aa-sync-worker
npm install
cp wrangler.toml.example wrangler.toml
```
1. 编辑 `wrangler.toml`（该文件已加入 `.gitignore`，切勿提交至公开仓库），取消 `routes` 注释并绑定你的自定义域名（国内直连建议绑定自定义域名，避免使用 `*.workers.dev`）：
   ```toml
   routes = [
     { pattern = "<your-domain.example.com>", custom_domain = true }
   ]
   ```
2. 设置服务端 HMAC 私钥（必填）：
   ```bash
   npx wrangler secret put SERVER_SECRET
   ```
3. （可选）设置建房口令，限制仅持有口令的房主可创建新房间（好友凭二维码/口令加入无需填写）：
   ```bash
   npx wrangler secret put CREATE_ROOM_PASSCODE
   ```
4. 部署上线：
   ```bash
   npm run deploy
   ```
5. **边缘防刷建议**：在 Cloudflare 控制台 `Security → Security rules → Rate limiting rules` 中，为 `URI Path equals /rooms` 且 `Request Method equals POST` 添加速率限制规则（如单 IP 每 `10 seconds` 超过 `3` 次 `Block`），在边缘节点零成本拦截恶意刷房。

### 2. App 客户端配置
1. 打开 App → 开启「设置 → 多账本」→ 长按底部「记账」进入 **「多账本管理」**。
2. 点击右上角 **「AA 同步服务器」**（或在 AA 账本页的「多人同步」面板右上角点击 **「服务器」**）。
3. 填写你的自定义 Worker 域名（如 `https://<your-domain.example.com>`），若服务端配置了建房口令则一并填写，点击 **「保存」**（配置仅保存在本机）。

---

## 项目结构

```text
budgetapp/
├── app/                                      # Android 客户端主模块 (compileSdk 36 / minSdk 26)
│   └── src/main/
│       ├── assets/                           # 本地离线向量模型与词表 (bge-small-zh-v1.5)
│       ├── java/com/example/budgetapp/
│       │   ├── aa/                           # AA 分账计算、AES-256-GCM 加密、同步引擎与快捷接管
│       │   ├── database/                     # Room 数据库实体、DAO 与多版本迁移
│       │   ├── miuix/                        # Miuix Compose 主题、实时毛玻璃引擎、三态日历与全套页面
│       │   ├── service/                      # 控制中心快捷磁贴服务
│       │   ├── ui/                           # 传统 XML 页面、AI 记账助手与兼容入口
│       │   ├── util/                         # 分类、自动资产、WebDAV、导入导出与触感工具
│       │   ├── viewmodel/                    # MVVM ViewModel 与 LiveData 状态管理
│       │   └── xiaoai/                       # 小爱同学 / 支付弹窗半静默记账与悬浮确认窗
│       └── java/com/google/android/accessibility/selecttospeak/
│                                             # 无障碍自动记账与本地向量分类核心服务
├── aa-sync-worker/                           # Cloudflare Workers + Durable Objects 端到端加密同步后端
├── docs/                                     # 需求与交互设计文档
├── build.gradle.kts                          # 根 Gradle 配置
└── settings.gradle.kts                       # 仓库镜像与模块配置
```

---

## 本地构建与开发

### 环境要求
- **JDK**：JDK 11 或更高版本
- **Android SDK**：`compileSdk = 36`，`minSdk = 26`，`targetSdk = 36`
- **构建工具**：Gradle Wrapper（内置，已配置阿里云与 Maven Central / Google / JitPack 镜像）

### 构建步骤
1. 克隆仓库并进入根目录：
   ```bash
   git clone https://github.com/cypressincloud/Tally.git
   cd Tally
   ```
2. （可选）如需预置默认 AA 同步域名，可在根目录创建 `aa_sync.local.properties`（已加入 `.gitignore`）：
   ```properties
   AA_SYNC_HOST=https://<your-domain.example.com>
   ```
3. （可选）如需构建正式签名 Release 包，可参考 `keystore.properties.template` 与 `build.gradle.kts.signing-example` 配置签名信息。
4. 执行构建：
   ```bash
   # 编译 Debug APK
   ./gradlew assembleDebug

   # 直接安装到已连接的设备
   ./gradlew installDebug

   # 编译 Release APK
   ./gradlew assembleRelease
   ```

---

## 开源致谢

感谢以下优秀开源项目对本应用的支持（完整列表可在 App 内「设置 → 关于 → 开源许可」查看）：
- [Miuix (compose-miuix-ui)](https://github.com/compose-miuix-ui/miuix) — Apache 2.0
- [Haze (chrisbanes/haze)](https://github.com/chrisbanes/haze) — Apache 2.0
- [Jetpack Compose & AndroidX](https://developer.android.com/jetpack) — Apache 2.0
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) & [BAAI/bge-small-zh-v1.5](https://huggingface.co/BAAI/bge-small-zh-v1.5) — MIT
- [OkHttp](https://github.com/square/okhttp) & [ZXing](https://github.com/zxing/zxing) — Apache 2.0
- [MPAndroidChart](https://github.com/PhilJay/MPAndroidChart) & [Apache POI](https://poi.apache.org/) — Apache 2.0
- [lunar-java](https://github.com/6tail/lunar-java) — MIT ｜ [AndroidSVG](https://github.com/BigBadaboom/androidsvg) — Apache 2.0 ｜ [Shizuku API](https://github.com/RikkaApps/Shizuku-API) — Apache 2.0

---

## 开源许可

本项目基于 [Apache License 2.0](LICENSE) 开源。
