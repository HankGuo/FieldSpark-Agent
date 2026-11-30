# 野巡智脑 · FieldSpark Agent — 闲置安卓离线外业快速指南

> **开源致谢**：基于 [OpenBMB/MiniCPM-V-Apps](https://github.com/OpenBMB/MiniCPM-V-Apps)（及推理底座 [tc-mb/llama.cpp-omni](https://github.com/tc-mb/llama.cpp-omni)）二次开发，遵循 MIT 协议开源。

---

## 一、设计定位与硬件下限穿透逻辑

1. **真实断网刚需**：在林区、湿地、矿区与野外调研现场开启飞行模式物理断网运行，彻底消除云端依赖与流量账单。
2. **以 2018 年 Nokia X6 实体机作为下限验证标尺**：
   - 在 **Nokia X6（TA-1099 / 骁龙 636 ARMv8.0-A 无 `dotprod/fp16` / 6GB RAM / Android 9）** 上完成了真机无 Mock 全闭环实测：自动命中 `ggml-cpu baseline` 零崩溃，通过 `n_ubatch = 512`（将 `CPU compute buffer` 从 `1962.24 MiB` 压降至 **`490.56 MiB`**）与 OpenBMB 官方 `4x` 轻量视觉投影（总计仅 **`1.46 GiB`**）稳健运行。
   - **向下兼容即向上通吃**：既然 8 年前入门级旧机都能跑通基础闭环，任何更强硬件（2019+ 带 `dotprod/fp16/i8mm` 的闲置旧旗舰或中端安卓机）均可直接获得数倍加速。
3. **五步工程闭环而非聊天框**：
   - **① 端侧感知**：先客观提取结构化视觉特征，不强行猜名；
   - **② 离线知识包检索**：从便携式 `.fpack` SQLite B-Tree（CJK 双字/三字 + 平滑 IDF 加权，零 FTS5 兼容隐患，实测兼容 Android 9）召回 Top 候选及易混区分规则；
   - **③ KV 复用对比与边界克制**：二阶段直接继承一阶段图像 KV Cache 免除重复 ViT 编码；识别入侵/病虫害 → 标红 `ANOMALY_ALERT`；证据不足 → 触发 **`NEED_RECHECK` 主动追问补拍/人工特征确认**；未命中知识库 → 克制标记 `UNKNOWN_FOR_EXPERT` 拒答不瞎编；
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

## 三、闲置安卓一键装机与实地测试步骤

```bash
chmod +x tools/install_on_android.sh
./tools/install_on_android.sh
```

1. **下载与加载模型**：首次在 Wi-Fi 下点击右上角「模型管理」：
   - 老旧 / 剩余存储吃紧机型（如 Nokia X6）：选择 **`MiniCPM-V-4.7-1B (4x 轻量版)`**（约 `1.46 GiB`）；
   - 中高端或空间充足机型：可选标准版 **`MiniCPM-V-4.7-1B (Q4_K_M)`**（约 `1.67 GiB`）及 **`MiniCPM-OCR 1.0`**。
2. **开启飞行模式实测**：顶部状态栏变绿显示 `Offline Airplane Mode`，零流量下完成拍照识别、人机鉴别勾选与 CSV/Markdown 台账导出。

---

## 四、测试与构建命令

- `python3 -m unittest -v tools/fpack_builder/test_build_fpack.py`
- `cd MiniCPM-V-demo-Android && ./gradlew testDebugUnitTest --console=plain`
- `cd MiniCPM-V-demo-Android && ./gradlew assembleDebug`
