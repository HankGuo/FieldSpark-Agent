# 野巡智脑 · FieldSpark Agent（OpenBMB 火种计划 S2 进阶挑战赛道作品）

> **开源致谢与二次开发声明**：本项目基于 [OpenBMB/MiniCPM-V-Apps](https://github.com/OpenBMB/MiniCPM-V-Apps)（及推理底座 [tc-mb/llama.cpp-omni](https://github.com/tc-mb/llama.cpp-omni)）进行二次开发，遵循原项目开源协议并向 OpenBMB 社区贡献端侧外业 Agent 闭环方案与老旧安卓机适配。

---

## 一、项目定位与火种计划 S2 赛道契合点

- **目标赛道**：OpenBMB 火种计划 S2 — **进阶挑战赛道｜让任务跑起来（On-Device Agent Challenge）**
- **硬性契合点**：
  1. **真实不可替代的断网刚需**：在林区、湿地、矿区与野外调研现场开启飞行模式物理断网运行，彻底杜绝云端依赖。
  2. **S2 指定主力模型全本地运行**：在 Android `arm64-v8a`（针对 2019 年闲置 **华为 P30 Pro · 麒麟 980 + 8GB RAM + IP68 防水 + 鸿蒙 4 APK 兼容** 实机工况优化）端侧原生接入：
     - **`MiniCPM-V 4.7 1B (Q4_K_M)`**（新增 JNI `472` ChatML deferred-image 适配，负责视觉特征抽取与候选闭卷比对）
     - **`MiniCPM-OCR 1.0`**（负责植物科普铭牌、采样编号卡的端侧高精度文字提取）
  3. **完整 Agent 闭环而非普通聊天框**：
     - **① 端侧感知**：先客观提取结构化视觉特征，不强行猜名；
     - **② 离线知识包检索**：从便携式 `.fpack` SQLite B-Tree（CJK 双字/三字索引，零 FTS5 系统兼容隐患）召回 Top-3 候选及易混区分规则；
     - **③ 闭卷对比与边界克制**：识别清晰且确认 → 正常入库；识别入侵/病虫害/设施隐患 → 标红 `ANOMALY_ALERT`；画质模糊或缺乏鉴别细节（如看不清叶柄浮囊、岩石硬度）→ 自动触发 **`NEED_RECHECK` 主动追问补拍/人工特征确认**；未命中知识库 → 克制标记 `UNKNOWN_FOR_EXPERT` 拒答不瞎编；
     - **④ 缺项核验与台账交付**：自动检测点位/GPS 缺项，保存存证照片并一键导出 **UTF-8 BOM Excel CSV** 与 **Markdown 巡检报告**。

---

## 二、怎么制作与导入本地知识库（`.fpack`）

端侧 1B 小模型不可能记住全网冷门物种或本地养护规范，本项目通过 **「可插拔区域知识包 `.fpack`」** 解决：

```bash
# 1. 编译打包《成都兴隆湖湿地生态巡检包》（18 条实测档案）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/xinglong_lake_wetland.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/xinglong_lake_wetland_v1.fpack

# 2. 跨领域示例：编译《通用野外地质露头与常见岩石包》（10 条档案）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/field_geology_basics.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/field_geology_basics_v1.fpack
```

- **App 内导入**：点击主界面顶部「知识库」→「导入 `.fpack/.zip`」，内置 Zip-Slip 路径穿越防护与 `kb.db` SHA-256 完整性校验，切换后即时生效。

---

## 三、成都兴隆湖实拍与投稿 Demo 脚本建议

1. **硬件出场（15 秒）**：展示一台 2019 年闲置 **华为 P30 Pro**（套 30 元户外防摔挂绳壳，利用其原生 IP68 与光学长焦），**当着镜头打开飞行模式**，顶部状态条变绿显示「纯离线断网运行中」。
2. **Case 1（主动追问补拍 + 异常预警）**：拍湖岸水生植物远景 → Agent 召回《兴隆湖湿地包》候选「梭鱼草 / 凤眼莲」，因远景看不清叶柄浮囊而**拒绝瞎猜**并触发 `NEED_RECHECK` → 点击现场鉴别确认或补拍叶柄 → 转为 **`ANOMALY_ALERT` 入侵预警**，写入台账。
3. **Case 2（双模型接力：`MiniCPM-OCR 1.0` 铭牌归档）**：切换「铭牌·记录卡 OCR」模式，拍摄兴隆湖绿道植物科普牌或手写样方编号卡 → 离线提取学名与编号并自动关联水杉等知识档案。
4. **Case 3（边界克制 + 交付结果）**：拍一个知识包外无关物体 → 展示系统诚实标记「待专家复核」；随后打开「台账」，一键导出 CSV/Markdown 报告。

---

## 四、测试验证命令

- **Python 知识包打包与检索单测**：`python3 -m unittest -v tools/fpack_builder/test_build_fpack.py`
- **Android JVM 单元测试**：`cd MiniCPM-V-demo-Android && ./gradlew testDebugUnitTest`
- **Android 真机/模拟器集成与 E2E 测试**：`cd MiniCPM-V-demo-Android && ./gradlew connectedDebugAndroidTest`
- **编译 APK**：`cd MiniCPM-V-demo-Android && ./gradlew assembleDebug`
