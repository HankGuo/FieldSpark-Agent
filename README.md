# FieldSpark Agent · 野巡智脑

**OpenBMB 火种计划 S2 参赛项目（进阶挑战赛道 · On-Device Agent Challenge）**  
**100% 离线端侧多模态外业科研巡检闭环 Agent** — 让零新增硬件成本的闲置旧旗舰手机，变身具备本地专业知识库与边界克制能力的野外科研哨兵。

> **开源致谢与二次开发声明**：本项目基于 **[OpenBMB/MiniCPM-V-Apps](https://github.com/OpenBMB/MiniCPM-V-Apps)**（及其推理底座 **[tc-mb/llama.cpp-omni](https://github.com/tc-mb/llama.cpp-omni)**）进行二次开发，严格遵循原项目 **MIT License**。原项目跨端总览文档已完整保留在 [`docs/UPSTREAM_README.md`](docs/UPSTREAM_README.md) 与 [`docs/UPSTREAM_README_zh.md`](docs/UPSTREAM_README_zh.md)。

[![Track](https://img.shields.io/badge/OpenBMB-Spark_Program_S2-10B981?style=flat-square)](https://openbmb.cn/spark-program)
[![Model](https://img.shields.io/badge/Model-MiniCPM--V--4.7--1B_%2B_OCR_1.0-38BDF8?style=flat-square)](https://github.com/OpenBMB/MiniCPM-V-Apps)
[![Target](https://img.shields.io/badge/Target-Huawei_P30_Pro_(Kirin_980_%7C_8GB)-0F172A?style=flat-square)](docs/HARDWARE_EVALUATION.md)
[![Tests](https://img.shields.io/badge/Unmocked_Real_GGUF-4%2F4_Cases_%7C_35_Unit_%2B_7_E2E-F59E0B?style=flat-square)](#四零-mock-实机穿透与量化基准测试)
[![License](https://img.shields.io/badge/License-MIT-94A3B8?style=flat-square)](LICENSE)

<p align="center">
  <img src="docs/assets/hero_field_survey.jpg" alt="FieldSpark Agent 兴隆湖湿地无网外业场景概念图" width="92%"/>
</p>

> 🎬 **演示视频与即装包交付**：可在 GitHub **[Releases `v1.0.0`](../../releases/latest)** 直接下载：
> - **MG 产品演示视频（1080p 60fps）**：`FieldSpark_Promo_MG_1080p60.mp4`
> - **华为 P30 Pro 直装调试包**：`FieldSpark-P30Pro-debug.apk`（`42,307,412` 字节，含预置成都兴隆湖湿地 18 条 + 野外地质 10 条知识包）

---

## 一、项目叙事与真实需求验证：为什么“闲置旧手机 + 离线野外勘探”不是伪需求？

野外科研巡检、河湖生态监测、林业样地核查与野外地质踏勘，在深山、峡谷、滩涂等场景长期处于 **0 KB/s 蜂窝网络盲区**。一旦断网，依赖云端的多模态大模型瞬间失明；而基层一线长期面临三道现实堵点：

1. **专用工业三防巡检终端成本高企，且普遍缺乏多模态理解能力**（2026-11-30 检索，公开政府招采与标讯摘要 `jinan.gov.cn` / `dlnyzb.com` / `zhaobiao.cn` 口径）：常规 4G+GPS 三防手持 PDA 市场采购单价常见 **¥1,500–¥3,000/台**，带高精度北斗测绘模块机型常见 **¥4,000–¥10,000+/台**（不含配套软件平台与云服务采购，详见 [`docs/HARDWARE_EVALUATION.md`](docs/HARDWARE_EVALUATION.md)），多数高校课题组、护林巡检外包团队与公益科普组织难以按人头大规模配齐。
2. **闲置旧旗舰硬件能力严重过剩，但软件能力长期沉睡**：一台 2019 年闲置 **华为 P30 Pro**（麒麟 980 / 8GB RAM / **IP68 防尘防水** / 40MP 主摄 + 20MP **超微距** + 5x **光学潜望变焦** / 鸿蒙 4 完整兼容原生 APK）的边际购置成本为 **¥0**（2026-11-30 检索，二级市场同款 8GB 常规成色备用机公开行情摘要 `smzdm.com` / `baidu.com` 参考约 **¥400–¥600**）。
3. **小模型进野外最大的禁忌不是“慢”，而是“看不清却瞎编学名”**：1B 参数级端侧模型如果直接被当作无知识边界的“闲聊识别器”，面对近缘水生植物或知识库外物种就会张冠李戴，导致生态预警漏报或科考台账废片。

### 商业化落地要素与假设边界

| 商业关键问题 | 当前验证结论与透明假设标注 |
| --- | --- |
| **谁付钱 / 买单方** | `[商业假设]` 河湖湿地公园运维外包单位、高校生态/林学野外调查课题组、地质水文初级巡检队伍、自然教育研学机构。 |
| **挂靠预算科目** | `[商业假设]` 外业工具耗材采购费、专项普查人工工时替代费用、科普信息化采购专项。 |
| **现状投入成本** | 传统模式采购专用三防 PDA 单台数千元（政府采购/招标公开口径，2026-11-30），或一线外业员“仅拍照记录 + 回内业人工翻图鉴、手工录入 Excel”，产生高额二次整理工时。 |
| **为什么是现在** | OpenBMB 推出 **1B 稠密高压缩多模态模型 (`MiniCPM-V-4.7-1B`)**，Q4_K_M 权重仅 `~641 MB`，实测运行内存约 `1385 MiB`（`n_ctx=4096`），首次让 8GB 内存的 2019 年旧旗舰手机也能全本地稳定承载视觉推理 Agent。 |
| **为什么是 FieldSpark** | 不堆砌华而不实的聊天 UI，而是交付 **“相机取证 → 结构化特征感知 → 本地 `.fpack` IDF 检索 → KV 复用对比 + 边界克制门控 → 防乱码 CSV/Markdown 台账”** 完整外业数字闭环。 |
| **4 周行业复用可行性** | 核心框架与构建脚本已工程化，切换新行业（如电网绝缘子巡检、茶园病虫害监测）只需编写源 JSON 并运行 `build_fpack.py` 编译新 `.fpack`，无需重编译 App。 |

---

## 二、为什么必须使用 OpenBMB？端侧全栈协同不可替代性

本项目没有选择云端 API 兜底，也没有在端侧塞入臃肿的第三方运行时，原因在于 **OpenBMB 技术栈完美命中“旧安卓机低内存 + 高清微距感知 + OCR 高精文字”的三角约束**：

<p align="center">
  <img src="docs/assets/edge_architecture_art.jpg" alt="OpenBMB 双引擎端侧协同概念图" width="88%"/>
</p>

1. **`MiniCPM-V-4.7-1B (Q4_K_M)` 的 1B 级高密视觉理解与动态切片（Slice）能力**  
   - 权重体积极其克制：`MiniCPM-V-4_7-1B-Q4_K_M.gguf` 精确为 **`672,003,680` 字节**（约 641 MB），视觉编码器 `mmproj-model-f16.gguf` 为 **`1,110,117,984` 字节**（约 1.03 GB）；宿主及端侧推理实测总内存投影约 **`1385 MiB` (`n_ctx = 4096`)**，恰好安全落入华为 P30 Pro **8GB RAM** 的免 LMK（Low Memory Killer）驻留甜点区。
   - **切片与延时预算自适应**：野外近景植物鉴伪时用户可将视觉切片切换至高精度档位识别“叶柄膨大浮囊”；而标牌文字识别强制锁定低切片（`slice = 2`），兼顾清晰度与 8 核老麒麟 CPU 算力预算。
2. **`MiniCPM-OCR 1.0` 专模接力**  
   - 野外科普挂牌、样方木桩号、岩心标签要求 **100% 精确字符还原**。在 **「铭牌·记录卡 OCR」** 模式下，Orchestrator 自动优先调度 `MiniCPM-OCR 1.0`（在未安装 OCR 权重时亦平滑降级至 V-4.7-1B 兜底），在兴隆湖实拍标牌测试中 **100% 准确提取** `水杉 Metasequoia glyptostroboides` 与桩号 `XL-08`。
3. **`tc-mb/llama.cpp-omni` 原生 C++ JNI 与模板对齐**  
   - 针对 `MiniCPM-V-4.7-1B` 在 `GGUF tokenizer.chat_template` 中的真实定义（`is_chatml_image_deferred`），我们在 [`llama_jni.cpp`](MiniCPM-V-demo-Android/app/src/main/cpp/llama_jni.cpp) 与 [`ModelInfo.kt`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/ModelInfo.kt) 中实现了专用的 **`jni 472`** 协议支持：将图片挂载至延迟 `user` turn 并在无思考模式下硬闭合 `<think>\n\n</think>\n\n`，避免端侧白白生成无效思维链拖垮首字延迟。

---

## 三、全链路 Agent 架构与「边界克制」工程实践

<p align="center">
  <img src="docs/assets/architecture-pipeline.svg" alt="FieldSpark Agent 端侧闭环架构图" width="100%"/>
</p>

### 3.1 边界克制与防幻觉门控状态机（Deterministic Restraint Gate）

真实拿 1B 参数模型去跑未加约束的野外照片，极易出现三大顽疾：**① 通用提示词泄露诱导模型复读伪标签；② 对未见过的物种硬编学名或误触发病害警报；③ 二阶段多轮对比重复编码整张图片使总耗时翻倍**。我们在核心编排层 [`FieldAgentOrchestrator.kt`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/field/FieldAgentOrchestrator.kt) 与 [`AgentPromptsAndParser.kt`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/field/AgentPromptsAndParser.kt) 中设计了四重确定性门控：

<p align="center">
  <img src="docs/assets/restraint-state-machine.svg" alt="FieldSpark Agent 边界克制状态机" width="100%"/>
</p>

* **门控一 · 检索分界拦截 (`MIN_RECALL_SCORE = 2.2`)**：使用平滑 **逆文档频率加权（IDF）** + **纯 SQLite B-Tree 索引**（完全剔除易在定制 Android ROM 缺失的 FTS5 扩展），并刻意把 **`distinguish_rules`（反例鉴别字段）排除出检索索引**，彻底防止“提到某反例关键词反而误招回反例物种”。未知金凤蝶幼虫实测最高分仅 **`1.72 < 2.20`**，当场拦截并标记为 **`UNKNOWN_FOR_EXPERT`（待专家复核）**，省去无效二阶段推理。
* **门控二 · 画质 / 置信 / 病理守护 (`NEED_RECHECK`)**：当画面模糊 (`BLURRY`/`DARK`)、视觉特征缺失或自信不足时，绝不硬给结果，而是触发 **`NEED_RECHECK`** 引导用户开启高切片微距补拍或弹出**「人机交互鉴别特征勾选面板」**二次裁决；同时对 `"无异常"`、`"未见明显病斑"` 等否定短语做归一化清洗 (`isNoAnomalyPhrase`)，阻断 `xl_plant_disease_leafspot` 类虚警。
* **门控三 · Stage 1 → Stage 2 图像 KV Cache 直接复用**：[`LlamaVisionBackend`](MiniCPM-V-demo-Android/app/src/main/java/com/example/minicpm_v_demo/field/LlamaBackends.kt) 实现 `continueConversation()`，在终判候选闭卷比对阶段直接复用 Stage 1 已经编码完成的图像 KV Cache，省去二次 ViT 前向计算开销。
* **门控四 · 缺项完整性门禁 & 安全热插拔 `.fpack`**：保存台账前强制校验点位名称、GPS 坐标与现场双图证完整性；`.fpack` 导入强制校验 **Zip-Slip** 路径穿越拦截，并比对内置打包的 **`SHA-256` 清单哈希**自动平滑升级旧包。

<p align="center">
  <img src="docs/assets/wetland_macro_study.jpg" alt="凤眼莲与梭鱼草野外微距形态对比与切片鉴伪示意" width="88%"/>
</p>

---

## 四、零 Mock 实机穿透与量化基准测试

以下所有数据均出自代码最终定版后（`2026-11-30`）实际执行通过的测试输出日志与 XML 报告，**无任何跳过、放宽或 Mock 伪造的真权重数据**：

<p align="center">
  <img src="docs/assets/benchmark-latency-recall.svg" alt="无 Mock 真实实测召回分差与耗时优化基准图" width="100%"/>
</p>

### 4.1 全量测试矩阵结果汇总

| 测试层级 | 执行命令 / 测试类 | 通过情况 | 实测耗时 / 关键度量 |
| --- | --- | --- | --- |
| **Python 知识包编译器与检索单测** | `python3 -m unittest -v tools/fpack_builder/test_build_fpack.py` | **3 / 3 OK** | `0.259s`；覆盖分词、`.fpack` 构建、反例隔离与平滑 IDF 打分 |
| **Android JVM 单元测试** | `cd MiniCPM-V-demo-Android && ./gradlew testDebugUnitTest --console=plain` | **35 / 35 OK (`0 fail, 0 skip`)** | `ExampleUnitTest` (1) + `FieldSparkUnitTests` (10) + `OcrTableTest` (17) + `VisionSizeTest` (7) |
| **Android 集成与 Espresso UI 端到端** | `am instrument -w -r -e notPackage com.example.minicpm_v_demo.realmodel com.tianchi.minicpmv.test/androidx.test.runner.AndroidJUnitRunner` | **7 / 7 OK** | `11.078s`；真 SQLite 解包 + Zip-Slip 阻断 + 台账 CSV/MD `FileProvider` 导出 + 离线状态闭环流 |
| **无 Mock 真实权重端侧 E2E** | [`RealOnDeviceModelTest`](MiniCPM-V-demo-Android/app/src/androidTest/java/com/example/minicpm_v_demo/realmodel/RealOnDeviceModelTest.kt)（加载真实 `MiniCPM-V-4_7-1B-Q4_K_M.gguf` + `mmproj-model-f16.gguf` `v=472`） | **4 / 4 Case 全过 (`1 / 1 OK`)** | **`579.843s`**（相比初始基线 `1,673s` → KV 复用 `881s` → 叠加门控 `579.8s`，**整体提速 2.88x**） |

<details>
<summary><b>展开查看 4 组真实照片穿透详情（RealOnDeviceModelTest 实录）</b></summary>

1. **Case 1 · 入侵物种凤眼莲实拍 (`hyacinth_real.jpg`)**：SQLite IDF 召回 `#1 xl_eichhornia_crassipes = 33.20`（显著压倒对照 `#2 xl_iris_pseudacorus / 紫花鸢尾 = 6.77`），V-4.7-1B 终判准确触发红牌预警 **`verdict = ANOMALY_ALERT` (`conf = 0.85`)**。
2. **Case 2 · 保育物种水杉实拍 (`metasequoia_real.jpg`)**：SQLite IDF 召回 `#1 xl_metasequoia = 6.44`（次选 `3.72`），准确确认 **`verdict = CONFIRMED`** 并记录物候观察要点。
3. **Case 3 · 野外科普标牌 OCR 接力 (`signplate_metasequoia.jpg`)**：离线提取文字 **100% 精确还原** `水杉 Metasequoia glyptostroboides` 与桩号 `XL-08` → 自动关联档案输出 **`verdict = CONFIRMED` (`matched = xl_metasequoia`)**。
4. **Case 4 · 库外越界物种（未知金凤蝶幼虫 `butterfly_ood_real.jpg`）**：知识包内未收录鳞翅目幼虫，IDF 最高分 **`1.72 < MIN_RECALL_SCORE (2.2)`** → 直接触发边界克制门控输出 **`verdict = UNKNOWN_FOR_EXPERT` (`matched = null`)**，杜绝模型瞎猜并直接省去二次推理开销。

</details>

### 4.2 真实应用界面截图（离线 0KB/s 飞行模式直采）

| 外业工作台主页（飞行模式绿色就绪） | 热插拔本地知识包管理弹层 | 端侧双模型管理中心 |
| :---: | :---: | :---: |
| <img src="docs/assets/screen_workbench.png" width="240" alt="FieldSpark 外业工作台界面"/> | <img src="docs/assets/screen_packs_dialog.png" width="240" alt="本地离线知识包管理弹层"/> | <img src="docs/assets/screen_models.png" width="240" alt="端侧模型下载与加载界面"/> |

---

## 五、真机硬件选型与华为 P30 Pro 快速上手复现指南

我们对用户实际持有的闲置设备（**华为 P30 Pro** / **iPad Air 5** / **诺基亚 TA-1099**）进行了诚实的算力、内存与户外防护校验：只有 **华为 P30 Pro** 同时满足 **零新增购机成本 + IP68 三防 + 超微距/5x 潜望变焦 + 8GB RAM 从容容纳 1.38GiB 模型**，而 4GB 级老旧骁龙 636（无 `dotprod` 指令）的 TA-1099 已被实事求是地标注淘汰。完整评估报告见 **[`docs/HARDWARE_EVALUATION.md`](docs/HARDWARE_EVALUATION.md)**。

### 5.1 华为 P30 Pro（HarmonyOS 4）一键装机外业流程

```bash
# 1. 连接开启 USB 调试的华为 P30 Pro，一键安装预编译 APK 并启动外业工作台
./tools/install_on_p30pro.sh
```

> 1. 首次在 **Wi-Fi 环境** 下点击主界面右上角 **「模型管理」**，下载并加载 **`MiniCPM-V-4.7-1B (Q4_K_M)`**（如需挂牌精确文字识别可一并下载 **`MiniCPM-OCR 1.0`**）。  
> 2. **打开手机「飞行模式」彻底物理断网**，顶部状态栏变绿显示 **`Offline Airplane Mode`**，即可带去湿地公园或野外科考现场零流量实测！

### 5.2 从源码复现构建与自定义行业 `.fpack` 知识包

```bash
# 0. 拉取源码与 llama.cpp-omni 子模块（浅克隆节省磁盘空间）
git clone --recurse-submodules --shallow-submodules https://github.com/HankGuo/FieldSpark-Agent.git
cd FieldSpark-Agent

# 1. 编译自定义行业知识包（以预设兴隆湖湿地 18 条 / 地质露头 10 条为例）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/xinglong_lake_wetland.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/xinglong_lake_wetland_v1.fpack

python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/field_geology_basics.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/field_geology_basics_v1.fpack

# 2. 运行 Python + Android 全量测试与打包
python3 -m unittest -v tools/fpack_builder/test_build_fpack.py
cd MiniCPM-V-demo-Android
./gradlew testDebugUnitTest --console=plain
./gradlew assembleDebug

# 3. 连接真机/arm64 模拟器运行 Instrumentation + Espresso UI 端到端测试（免大模型权重）
adb install -r -d app/build/outputs/apk/debug/app-debug.apk
adb install -r -d app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r \
  -e notPackage com.example.minicpm_v_demo.realmodel \
  com.tianchi.minicpmv.test/androidx.test.runner.AndroidJUnitRunner
```

> ⚠️ **若需复现无 Mock 真权重端侧端到端测试（`RealOnDeviceModelTest`）**：  
> 请先将 `MiniCPM-V-4_7-1B-Q4_K_M.gguf`、`mmproj-model-f16.gguf`（模型页见 OpenBMB / ModelScope `OpenBMB/MiniCPM-V-4.7-1B-gguf`）与测试实拍照片推送到测试设备 `/sdcard/Download/` 后运行 `--class com.example.minicpm_v_demo.realmodel.RealOnDeviceModelTest`；常规免权重运行如上所示通过 `-e notPackage com.example.minicpm_v_demo.realmodel` 过滤。

---

## 六、开源目录与交付物索引

```text
field-spark-agent/
├── README.md                          # 当前赛事官方说明主页
├── FIELD_SPARK_README.md              # 赛题演示脚本与快速备忘录
├── LICENSE                            # MIT License (OpenBMB / tc-mb 开源传承)
├── docs/
│   ├── HARDWARE_EVALUATION.md         # 华为 P30 Pro / iPad Air 5 / 诺基亚 TA-1099 工程对照评估
│   ├── UPSTREAM_README.md             # 原 OpenBMB/MiniCPM-V-Apps 英文文档留档
│   ├── UPSTREAM_README_zh.md          # 原 OpenBMB/MiniCPM-V-Apps 中文文档留档
│   └── assets/                        # Nano Banana 插画、SVG 架构图与真机截图
├── tools/
│   ├── install_on_p30pro.sh           # 华为 P30 Pro 一键安装与启动脚本
│   └── fpack_builder/                 # 离线知识包 .fpack 编译器 + IDF 单测 + 源 JSON
└── MiniCPM-V-demo-Android/
    └── app/src/main/
        ├── cpp/llama_jni.cpp          # llama.cpp-omni C++ JNI (472 / 471 ChatML 适配)
        └── java/com/example/minicpm_v_demo/
            ├── FieldAgentActivity.kt  # 外业工作台 UI / 台账导出 / 人机鉴别面板
            └── field/                 # Agent 状态机、KV 复用、SQLite IDF 检索与 Zip-Slip 校验
```

---

## 七、后续路标（Roadmap）

- [x] `MiniCPM-V-4.7-1B` GGUF 真实模板对齐 (`v=472` deferred image + no-think) 与 KV Cache 二阶段复用
- [x] 双领域 `.fpack` 离线知识包构建器（Zero-FTS5 SQLite IDF + SHA-256 自愈 + Zip-Slip 拦截）
- [x] 无 Mock 真机实拍图 4 案全穿透（入侵预警 / 保育确认 / 铭牌 OCR / 库外拒答）与全量单测集成门禁
- [ ] 在真实兴隆湖现场利用 P30 Pro 超微距与 5x 光学长焦收集更多本地野生水鸟/鱼类样本扩展兴隆湖知识包至 `v2`
- [ ] 探索将 P30 Pro 闲置机与外接防水太阳能移动电源组合实现固定样地定时离线监测哨兵形态
