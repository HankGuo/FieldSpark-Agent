# 野巡智脑 · FieldSpark Agent — 兴隆湖离线外业快速指南

> **开源致谢**：基于 [OpenBMB/MiniCPM-V-Apps](https://github.com/OpenBMB/MiniCPM-V-Apps)（及推理底座 [tc-mb/llama.cpp-omni](https://github.com/tc-mb/llama.cpp-omni)）二次开发，遵循 MIT 协议开源。

---

## 一、设计定位与断网闭环

1. **真实断网刚需**：在林区、湿地、矿区与野外调研现场开启飞行模式物理断网运行，彻底消除云端依赖与流量账单。
2. **双模型端侧协同**：在 Android `arm64-v8a`（针对 2019 年闲置 **华为 P30 Pro · 麒麟 980 + 8GB RAM + IP68 防水 + 鸿蒙 4 APK 兼容** 实机工况优化）端侧原生接入：
   - **`MiniCPM-V 4.7 1B (Q4_K_M)`**（新增 JNI `472` ChatML deferred-image 适配，负责视觉特征抽取与候选闭卷比对）
   - **`MiniCPM-OCR 1.0`**（负责植物科普铭牌、采样编号卡的端侧高精度文字提取）
3. **五步工程闭环而非聊天框**：
   - **① 端侧感知**：先客观提取结构化视觉特征，不强行猜名；
   - **② 离线知识包检索**：从便携式 `.fpack` SQLite B-Tree（CJK 双字/三字 + 平滑 IDF 加权，零 FTS5 兼容隐患）召回 Top-3 候选及易混区分规则；
   - **③ 闭卷对比与边界克制**：识别清晰确认 → 正常入库；入侵/病虫害 → 标红 `ANOMALY_ALERT`；画质模糊或缺乏鉴别细节（如看不清叶柄浮囊、岩石硬度）→ 自动触发 **`NEED_RECHECK` 主动追问补拍/人工特征确认**；未命中知识库 → 克制标记 `UNKNOWN_FOR_EXPERT` 拒答不瞎编；
   - **④ 缺项核验与台账交付**：自动检测点位/GPS 缺项，保存存证照片并一键导出 **UTF-8 BOM Excel CSV** 与 **Markdown 巡检报告**。

---

## 二、制作与导入本地知识库（`.fpack`）

```bash
# 1. 编译打包《成都兴隆湖湿地生态巡检包》（18 条档案）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/xinglong_lake_wetland.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/xinglong_lake_wetland_v1.fpack

# 2. 编译《通用野外地质露头与常见岩石包》（10 条档案）
python3 tools/fpack_builder/build_fpack.py \
  tools/fpack_builder/packs_src/field_geology_basics.json \
  -o MiniCPM-V-demo-Android/app/src/main/assets/packs/field_geology_basics_v1.fpack
```

* **App 内导入**：点击主界面顶部「知识库」→「导入 `.fpack/.zip`」，内置 Zip-Slip 路径穿越防护与 `kb.db` SHA-256 完整性校验，切换后即时生效。

---

## 三、成都兴隆湖户外实地自测流程

1. **飞行模式就绪**：华为 P30 Pro 安装 APK 并加载 `MiniCPM-V-4.7-1B (Q4_K_M)` 后开启「飞行模式」，顶部状态栏变绿显示 `Offline Airplane Mode`。
2. **场景 A（追问鉴伪 + 入侵预警）**：拍摄湖岸水生植物远景 → 候选「梭鱼草 / 凤眼莲」触发 `NEED_RECHECK` → 贴近超微距补拍叶柄膨大浮囊或勾选人工鉴别特征 → 转为 `ANOMALY_ALERT` 写入台账。
3. **场景 B（标牌接力归档）**：切换「Sign / Card OCR」拍摄科普挂牌或样方桩编号卡，自动关联水杉等知识档案。
4. **场景 C（越界拒答 + 导出交付）**：拍摄知识库外物种，确认拦截标记为 `UNKNOWN_FOR_EXPERT`（待专家复核）；打开「Ledger」一键导出 CSV / Markdown 日报。

---

## 四、测试与构建命令

- `python3 -m unittest -v tools/fpack_builder/test_build_fpack.py`
- `cd MiniCPM-V-demo-Android && ./gradlew testDebugUnitTest --console=plain`
- `cd MiniCPM-V-demo-Android && ./gradlew assembleDebug`
