# FieldSpark Agent · 野巡智脑

**100% 离线端侧多模态外业科研巡检闭环 Agent** — 以 **2018 年入门级闲置手机 Nokia X6（TA-1099 · 骁龙 636 · 6GB RAM · Android 9）** 为最低算力下限完成真机无 Mock 全闭环验证：如果连 8 年前无 `dotprod/fp16` 的旧手机都能零崩溃跑通端侧多模态巡检与防幻觉拒答，更强的闲置安卓设备（旧旗舰与主流机）只会跑得更快、更稳。

> **开源致谢与二次开发声明**：本项目基于 **[OpenBMB/MiniCPM-V-Apps](https://github.com/OpenBMB/MiniCPM-V-Apps)**（及其推理底座 **[tc-mb/llama.cpp-omni](https://github.com/tc-mb/llama.cpp-omni)**）进行二次开发，严格遵循原项目 **MIT License**。原项目跨端总览文档已完整保留在 [`docs/UPSTREAM_README.md`](docs/UPSTREAM_README.md) 与 [`docs/UPSTREAM_README_zh.md`](docs/UPSTREAM_README_zh.md)。

[![Engine](https://img.shields.io/badge/OpenBMB-MiniCPM--V--4.7--1B_(4x)_%2B_OCR_1.0-10B981?style=flat-square)](https://github.com/OpenBMB/MiniCPM-V-Apps)
[![Runtime](https://img.shields.io/badge/Runtime-llama.cpp--omni_%7C_Offline_Zero_Cloud-38BDF8?style=flat-square)](https://github.com/tc-mb/llama.cpp-omni)
[![Verified Floor](https://img.shields.io/badge/Verified_Floor-Nokia_X6_(SD636_%7C_6GB_%7C_Android_9)-0F172A?style=flat-square)](docs/HARDWARE_EVALUATION.md)
[![Tests](https://img.shields.io/badge/Unmocked_Real_GGUF-Nokia_X6_Physical_%2B_35_Unit_%2B_7_E2E-F59E0B?style=flat-square)](#四零-mock-实机穿透与量化基准测试)
[![License](https://img.shields.io/badge/License-MIT-94A3B8?style=flat-square)](LICENSE)

<p align="center">
  <img src="docs/assets/hero_field_survey.jpg" alt="FieldSpark Agent 无网野外生态巡检场景概念图" width="92%"/>
</p>

> 🎬 **演示视频与即装包交付**：可在 GitHub **[Releases `v1.0.0`](../../releases/latest)** 直接下载：
> - **MG 产品演示视频（1080p 60fps）**：`FieldSpark_Promo_MG_1080p60.mp4`（`38,389,895` 字节）
> - **Android arm64 通用直装包**：`FieldSpark-Android-arm64-debug.apk`（`43,426,152` 字节，实测覆盖 Nokia X6 Android 9+ 至新代安卓机，内建成都兴隆湖湿地 18 条 + 野外地质 10 条知识包）

---

## 一、场景价值与商业化逻辑：为什么“闲置旧手机 + 离线野外巡检”是合理且可落地的方案？

野外科研巡检、河湖生态监测、林业样地核查与野外地质踏勘，在深山、峡谷、滩涂等区域长期处于 **0 KB/s 蜂窝网络盲区**。一旦断网，依赖云端的多模态大模型瞬间失明；而基层一线长期面临三道现实堵点：

1. **专用工业三防巡检 PDA 采购门槛高，且普遍缺乏多模态视觉认知能力**（2026-11-30 检索，公开政府招采与标讯摘要 `jinan.gov.cn` / `dlnyzb.com` / `zhaobiao.cn` 口径）：常规 4G+GPS 三防手持 PDA 市场采购单价常见 **¥1,500–¥3,000/台**，带高精度北斗测绘模块机型常见 **¥4,000–¥10,000+/台**（不含配套软件平台与云服务研发预算，详见 [`docs/HARDWARE_EVALUATION.md`](docs/HARDWARE_EVALUATION.md)），高校课题组、护林/河湖巡检外包团队与公益科普组织难以按人头大规模配齐。
2. **闲置安卓旧机存量巨大，“下限跑得通、上限跑得快”**：
   - 本项目特意选用手头最严苛的 **2018 年入门级闲置手机 Nokia X6（TA-1099 / 骁龙 636 ARMv8.0-A 无 `dotprod/fp16` / 6GB RAM / Android 9）** 做实体机下限穿透——在不更换新机、边际硬件购置成本 **¥0** 的前提下，验证全离线端侧多模态闭环技术可行性；
   - 只要将同一套 APK 迁移至 2019–2023 年常见退役闲置手机（带 `dotprod/fp16/i8mm` 的麒麟/骁龙/天玑机型，二级市场 8GB 常规成色仅约 **¥400–¥600/台**，2026-11-30 `smzdm.com` / `baidu.com` 行情摘要），套一个二三十元的户外防水防摔挂绳壳即可成为高频生产级外业终端。
3. **小模型进野外最怕的不是慢，而是“看不清却瞎编学名”**：1B 参数级端侧模型如果直接当普通聊天框用，面对近缘水生植物或知识库外物种会张冠李戴，导致生态预警漏报或科考台账废片。

### 商业化落地要素与透明假设边界

| 商业关键问题 | 当前验证结论与假设标注 |
| --- | --- |
| **谁付钱 / 潜在买单方** | `[商业假设]` 河湖湿地公园管护外包单位、高校生态/林学野外调查课题组、地质水文初级巡检队伍、自然教育研学机构。 |
| **挂靠预算科目** | `[商业假设]` 外业巡检工具与耗材采购费、专项普查人工整理工时替代费用、科普数字化专项。 |
| **现状投入成本** | 传统模式采购专用三防 PDA 单台数千元（公开招采摘要，2026-11-30），或一线人员“仅拍照记录 + 回内业人工翻图鉴、手工抄录 Excel”，产生高额二次整理工时。 |
| **为什么是现在** | OpenBMB 推出 **1B 高密多模态模型 `MiniCPM-V-4.7-1B`** 及其官方 **`4x` 轻量视觉投影**（全套仅 **`1.46 GiB`**），经 `n_ubatch = 512` 调优后 `sched_reserve` 计算缓冲压至 **`490.56 MiB`**，首次让 6GB 内存的 2018 年旧手机也能全本地稳定驻留运行。 |
| **核心差异化与商用延展** | 交付的不是聊天壳，而是 **「可插拔 `.fpack` 行业知识包 + KV 复用对比 + 四重边界克制门控 + UTF-8 BOM CSV/Markdown 台账」** 标准外业闭环；换行业只需用 JSON 编译新 `.fpack`，无需重编译 App。 |
| **4 周行业复用可行性** | 底层引擎、打包器与验证门禁已就绪，扩充新场景（如茶园病虫害、输电绝缘子缺陷、岩石露头编录）只需编写词库 JSON 并执行 `build_fpack.py`。 |

---

## 二、为什么必须使用 OpenBMB？端侧全栈技术选型逻辑

<p align="center">
  <img src="docs/assets/edge_architecture_art.jpg" alt="OpenBMB 双引擎端侧协同概念图" width="88%"/>
</p>

1. **`MiniCPM-V-4.7-1B` 的极端压缩密度与官方 `4x` 轻量投影**  
   - **标准版**：`MiniCPM-V-4_7-1B-Q4_K_M.gguf`（`672,003,680` 字节 ≈ 641 MiB）+ `mmproj-model-f16.gguf`（`1,110,117,984` 字节 ≈ 1.03 GiB）= `1.67 GiB`。  
   - **旧机轻量版（Nokia X6 实体机实测验证）**：搭配 OpenBMB 官方 **`mmproj-model-f16-4x.gguf`**（`901,033,888` 字节 ≈ 859 MiB），全套权重压缩至 **`1.46 GiB`**，在剩余存储仅 `1.62 GiB` 的老旧实体机上无需删除用户文件即可直接部署。
2. **`MiniCPM-OCR 1.0` 专模接力**  
   - 野外植物科普牌、样方木桩与岩芯标签要求 100% 精确字符还原；切换到「铭牌·记录卡 OCR」模式可专模接力（未下载 OCR 权重时平滑回退至 V-4.7-1B），准确提取 `水杉 Metasequoia glyptostroboides` 与桩号 `XL-08`。
3. **`tc-mb/llama.cpp-omni` 原生跨芯片兼容（ARMv8.0 至 ARMv8.6 全覆）**  
   - 在 Nokia X6 骁龙 636（`dotprod=false fp16=false i8mm=false`）上，`CpuFeatures` 自动命中 **`ggml-cpu baseline`** 后端实现 **零 `SIGILL` 崩溃**；而在新代旗舰芯片上自动升级至 `v86` 加速库。
   - 在 [`llama_jni.cpp`](MiniCPM-V-demo-Android/app/src/main/cpp/llama_jni.cpp) 中原生落地 **`jni 472` (`is_chatml_image_deferred`)** 协议，硬关闭 `<think>` 节省首字等待，并暴露 Stage 1 → Stage 2 多轮对话 KV Cache 直接复用接口。

---

## 三、全链路 Agent 架构与面向低配旧机的真实工程优化

<p align="center">
  <img src="docs/assets/architecture-pipeline.svg" alt="FieldSpark Agent 端侧闭环架构图" width="100%"/>
</p>

### 3.1 从 Nokia X6 实机日志中挖出的 3 项关键工程优化

真正把代码推上 2018 年 Nokia X6 实体机跑之后，我们在 `logcat` 中抓到了模拟器和纸面推演绝对发现不了的真机隐患并逐一攻克：

1. **`n_ubatch: 2048 → 512`，实测直省 `1.47 GiB` 计算缓冲**：  
   - 初次在 Nokia X6 加载模型时，`sched_reserve` 竟预留了 **`1,962.24 MiB`** 的 CPU compute buffer；在 [`FieldAgentActivity.kt`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/FieldAgentActivity.kt) 与测试中显式配置 `nUbatch = 512` 后，实机日志立即回落至 **`490.56 MiB`（精确压降 4.00 倍）**，连续 21 分钟满载推理 `am_pss` 稳定在 **`1.75–1.79 GiB`**（仅占 6GB 运存 ~31%），彻底杜绝 OOM/LMK。
2. **基于 `CpuFeatures.hasDotprod` 的旧芯自适应切片与 KV Cache 复用**：  
   - 对缺少 `asimddp`（`dotprod`）的老旧 ARMv8.0-A CPU 自动默认 `slice = 1`（全景单图优先），同时在 Stage 2 候选闭卷比对时通过 [`LlamaVisionBackend.continueConversation()`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/field/LlamaBackends.kt) 直接继承 Stage 1 图像 KV Cache（`image = 0`），**在 Nokia X6 单案即跳过约 5 分钟重复 ViT 编码**！
3. **零 FTS5 依赖的 `.fpack` SQLite IDF 检索与边界克制门控**：  
   - 彻底抛弃老旧 Android 9 / 定制 ROM 易缺失的 FTS5，采用纯 B-Tree 倒排表 + CJK 二字/三字分词 + 平滑逆文档加权（IDF），剔除反例鉴别字段 `distinguish_rules` 避免反例词污染；配合 `MIN_RECALL_SCORE = 2.2`、否定短语过滤 (`isNoAnomalyPhrase`)、Zip-Slip 路径拦截与 SHA-256 自动升级机制，确保小模型看不清就追问 (`NEED_RECHECK`)、库外物种就拒答 (`UNKNOWN_FOR_EXPERT`)。

<p align="center">
  <img src="docs/assets/restraint-state-machine.svg" alt="FieldSpark Agent 边界克制状态机" width="100%"/>
</p>

<p align="center">
  <img src="docs/assets/wetland_macro_study.jpg" alt="凤眼莲与梭鱼草形态鉴别与切片协同示意" width="88%"/>
</p>

---

## 四、零 Mock 实机穿透与量化基准测试

以下所有数据均直接取自定版代码的真实运行日志（含 **Nokia X6 实体机 USB 实测** 与 **`arm64-v8a` 全套自动化回归**），**无 Mock 伪造、诚实披露边界**：

<p align="center">
  <img src="docs/assets/benchmark-latency-recall.svg" alt="无 Mock 真实实测召回分差与耗时优化基准图" width="100%"/>
</p>

### 4.1 实体机 + 自动化全量验证矩阵

| 验证维度 | 运行环境 / 硬件 | 通过情况 | 关键实测日志度量 |
| --- | --- | --- | --- |
| **Nokia X6 实体机 · 集成与 UI E2E** | **Nokia X6 (`DRG`, SD636, 6GB, Android 9 API 28)** | **7 / 7 OK** | **`7.194s`**；`ggml-cpu baseline` 零 `SIGILL` 加载、Android 9 真 SQLite `.fpack` 检索、Zip-Slip 阻断、CSV/MD `FileProvider` 导出、离线 UI 全链路全绿 |
| **Nokia X6 实体机 · 无 Mock 真权重实跑** | **Nokia X6 (`DRG`)** + `MiniCPM-V-4_7-1B-Q4_K_M.gguf` + `mmproj-model-f16-4x.gguf` (`1.46 GiB`, `nUbatch=512`, `slice=1`) | **Case 1 & Case 2 连续实测穿透（零崩溃 / 零 OOM）** | `CPU compute buffer`: `1962.24 → 490.56 MiB`；常驻 `am_pss`: `1.75–1.79 GiB`；**LLM 生成仅 `18–20s`**；Case 1 凤眼莲 `ANOMALY_ALERT (conf=0.85)`、Case 2 水杉 `#1 17.14 → CONFIRMED`；注：见下方诚实耗时与厂商后台清理说明 |
| **`arm64-v8a` 全套 4 案无 Mock 真权重 E2E** | `arm64-v8a` Android 14（无厂商后台杀进程干扰） | **4 / 4 Case 全过 (`1 / 1 OK`)** | **`579.843s`**（较基线 `1673s` → KV 复用 `881s` → 叠加越界门控 `579.8s`，**整体提速 2.88x**）：涵盖入侵预警 / 保育确认 / 标牌 OCR (`XL-08`) / 库外金凤蝶幼虫拒答 (`1.72 < 2.20`) |
| **Android JVM 单元测试** | `./gradlew testDebugUnitTest --console=plain` | **35 / 35 OK (`0 fail, 0 skip`)** | `ExampleUnitTest` (1) + `FieldSparkUnitTests` (10，含 `4x` 轻量模型映射) + `OcrTableTest` (17) + `VisionSizeTest` (7) |
| **Python `.fpack` 编译器单测** | `python3 -m unittest -v tools/fpack_builder/test_build_fpack.py` | **3 / 3 OK** | `0.161s`；覆盖 CJK 分词、双包编译与平滑 IDF 召回排序 |

> ⚠️ **关于 2018 年 Nokia X6 实体机实测边界的诚实说明**：
> 1. **算力瓶颈定位清晰**：在 2018 骁龙 636（无 `fp16/dotprod` 硬件指令）上，**1B 语言模型文本推理其实很快（生成 350 字结构化 JSON 仅需 `18–20s`）**，真正耗时的是纯软件模拟 FP16 的 27 层 ViT 单图编码（实测约 `314–320s` / 图）。因此 Nokia X6 的定位是 **「最低硬件门槛 PoC 与离线闭环验证机」**；换用任意带 `dotprod/fp16/i8mm` 的闲置旧旗舰或中端安卓机（详见 [`docs/HARDWARE_EVALUATION.md`](docs/HARDWARE_EVALUATION.md)），视觉编码即可成倍提速投入高频外业生产。
> 2. **Nokia Android 9 厂商后台清理提示**：实体机 `logcat` 捕获 Nokia 预装的 `[PowerSavingAppG3] BackgroundCleanService` 会在后台无界面测试连续运行约 20 分钟时强杀后台进程（`am_kill`），日常前台界面巡检不受影响；若在 Nokia 机型跑长耗时自动化测试，建议在系统电池优化中将本应用设为白名单。

### 4.2 真实应用界面截图（含 Nokia X6 实体机实采）

| 外业工作台主页（飞行模式绿色就绪） | 热插拔本地知识包管理弹层 | Nokia X6 实机模型管理（含 4x 轻量版） |
| :---: | :---: | :---: |
| <img src="docs/assets/screen_workbench.png" width="240" alt="FieldSpark 外业工作台界面"/> | <img src="docs/assets/screen_packs_dialog.png" width="240" alt="本地离线知识包管理弹层"/> | <img src="docs/assets/screen_models.png" width="240" alt="Nokia X6 实体机模型管理界面"/> |

---

## 五、闲置安卓一键装机与源码复现指南

### 5.1 USB 一键装机（适配 Nokia X6 Android 9+ 及各类 arm64 闲置手机）

```bash
# 连接开启 USB 调试的闲置安卓手机，一键安装并启动 FieldSpark Agent
./tools/install_on_android.sh
```

> 1. 首次在 **Wi-Fi 环境** 下点击主界面右上角 **「模型管理」**：  
>    - 老旧或存储吃紧机型（如 **Nokia X6**）：推荐下载 **`MiniCPM-V-4.7-1B (4x 轻量版)`**（约 `1.46 GiB`）；  
>    - 空间充足或中高端旧机：可选标准版 **`MiniCPM-V-4.7-1B (Q4_K_M)`**（约 `1.67 GiB`）及 **`MiniCPM-OCR 1.0`**。  
> 2. **打开手机「飞行模式」彻底物理断网**，顶部状态栏变绿显示 **`Offline Airplane Mode`**，即可前往户外开展零流量离线实测。

### 5.2 从源码构建与自定义行业 `.fpack` 知识包

```bash
# 0. 拉取源码与 llama.cpp-omni 子模块（浅克隆节省磁盘空间）
git clone --recurse-submodules --shallow-submodules https://github.com/HankGuo/FieldSpark-Agent.git
cd FieldSpark-Agent

# 1. 编译自定义行业知识包（预设兴隆湖湿地 18 条 / 野外地质 10 条）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/xinglong_lake_wetland.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/xinglong_lake_wetland_v1.fpack

python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/field_geology_basics.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/field_geology_basics_v1.fpack

# 2. 运行 Python + Android 全量单元测试与打包
python3 -m unittest -v tools/fpack_builder/test_build_fpack.py
cd MiniCPM-V-demo-Android
./gradlew testDebugUnitTest assembleDebug --console=plain

# 3. 连接任意 arm64 安卓真机（如 Nokia X6）运行 7 项集成与 UI 端到端测试
adb install -r -d app/build/outputs/apk/debug/app-debug.apk
adb install -r -d app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r \
  -e notPackage com.example.minicpm_v_demo.realmodel \
  com.tianchi.minicpmv.test/androidx.test.runner.AndroidJUnitRunner
```

> ⚠️ **复现无 Mock 真权重测试 (`RealOnDeviceModelTest`)**：将 `MiniCPM-V-4_7-1B-Q4_K_M.gguf`、`mmproj-model-f16-4x.gguf`（重命名为 `mmproj-model-f16.gguf`）或标准 `mmproj-model-f16.gguf` 及 4 张测试图推送至 `/sdcard/Android/data/com.tianchi.minicpmv/files/real_e2e/` 后运行 `-e class com.example.minicpm_v_demo.realmodel.RealOnDeviceModelTest`。

---

## 六、开源目录索引

```text
field-spark-agent/
├── README.md                          # 项目主页与实机验证基准
├── FIELD_SPARK_README.md              # 闲置安卓外业快速指南
├── LICENSE                            # MIT License (OpenBMB / tc-mb 开源传承)
├── docs/
│   ├── HARDWARE_EVALUATION.md         # Nokia X6 实体机下限实测与安卓硬件梯度评估
│   ├── UPSTREAM_README.md             # 原 OpenBMB/MiniCPM-V-Apps 英文文档留档
│   ├── UPSTREAM_README_zh.md          # 原 OpenBMB/MiniCPM-V-Apps 中文文档留档
│   └── assets/                        # Nano Banana 插画、SVG 架构图与真机截图
├── tools/
│   ├── install_on_android.sh          # 闲置安卓（Nokia X6 / 通用 arm64）一键安装脚本
│   ├── install_on_p30pro.sh           # 兼容入口（转发至 install_on_android.sh）
│   └── fpack_builder/                 # 离线知识包 .fpack 编译器 + IDF 单测 + 源 JSON
└── MiniCPM-V-demo-Android/
    └── app/src/main/
        ├── cpp/llama_jni.cpp          # llama.cpp-omni C++ JNI (472 / 471 ChatML 适配)
        └── java/com/example/minicpm_v_demo/
            ├── FieldAgentActivity.kt  # 外业工作台 / 旧机 nUbatch=512 + slice 自适应 / 台账导出
            └── field/                 # Agent 状态机、KV 复用、SQLite IDF 检索与 Zip-Slip 校验
```
