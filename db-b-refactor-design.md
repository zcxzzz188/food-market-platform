# 美食市集平台（food-market-platform）数据库 B 级大重构详细设计方案（T151 第 1 步）

- **任务编号**：T151（第 1 步：细化设计；后续第 2 步由 GPT 执行，第 3 步由 Gemini 独立审查）
- **编制方与模型**：Gemini（实际执行模型：Gemini 4 Neon；实际生效推理档位：xhigh）
- **编制日期**：2026-12-08
- **立项依据**：用户于 2026-12-08 14:04 正式批准 [db-optimization-plan.md](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/db-optimization-plan.md) 模块 C 全部 B 级重构项（**B-1 至 B-7**），明确以“**彻底去除 AI 味结构、严格守住核心业务语义红线**”为目标推进落地。
- **实库与代码基线**：MySQL `8.4.11`，Flyway **V22**（T148/T150 后实测状态），**58 张基础表**（含 `flyway_schema_history`）、**704 列**、283 索引、138 外键、196 CHECK 约束、0 视图（以 [database-schema.md](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/database-schema.md) 与 2026-12-08 只读实库核验为准）。
- **设计边界说明**：本步仅完成只读勘察与设计定稿，**不修改任何代码、迁移文件、数据库、配置或 `docs/01-产品需求与业务规则.md` 原文**，不重启服务，不执行 Git 写操作。

---

## 一、语义红线守门清单与实库关键发现

### 1.1 六条不可突破的语义红线

| 编号 | 语义红线 | 本设计落库保障机制 |
|---|---|---|
| **R-1** | **商户主体认证与经营资质认证的双轨独立效力与单向联动逻辑不变**（只许物理合并，不许逻辑合并） | `merchant_certification` 以 `cert_kind_code IN ('SUBJECT','QUALIFICATION')` 严格分轨；通过生成列 `current_slot` + `UNIQUE(merchant_id, cert_kind_code, current_slot)` 保证同一商户两轨各自独立存在当前行；`UNIQUE(merchant_id, cert_kind_code, certification_version)` 保持双轨独立版本序列；CHECK `ck_merchant_cert_subject_gate_scope` 硬约束单向联动门禁列仅允许在 `QUALIFICATION` 轨生效，严禁污染 `SUBJECT` 轨；`certification_ref` 仍强制区分 `^scert_` 与 `^qcert_` 前缀。 |
| **R-2** | **主办方组织认证与商户认证保持分离** | 主办方认证域仍独立于 `organizer` / `organizer_certification_case` / `organizer_certification_material` / `organizer_certification_history`，与商户域 `merchant_certification` 零合表、零共享状态机。 |
| **R-3** | **市集三轴状态机不变** | `food_market` 的 `lifecycle_status` / `application_status` / `public_status` 列、CHECK、状态转换与历史记录语义 100% 不动。 |
| **R-4** | **历史追溯不可丢失** | ① B-6 下线的 2 张只写不读表全部 62 行（`merchant_registration_history` 47 行含 `history_id=6` 指纹 + `merchant_qualification_subject_gate_history` 15 行）确定性迁入 `audit_log` 并逐行对账；② 实库查出的早期历史断链孤儿（45 行无父孤儿 + 18 行断审计引用）全部通过“归档 `audit_log` / 补齐 `audit_log` 存根”保真处理，绝不静默丢弃；③ 业务代码将原写 2 张下线表的路径改写为统一记录 `audit_log`。 |
| **R-5** | **对外 HTTP 接口与契约不变**（除 B-4 经核实后的明确说明） | 全部对外 `*_ref` 防枚举标识（`scert_*`/`qcert_*`/`case_*`/`mat_*`/`pol_*`/`hist_*`/`pub_*`/`aud_*`/`obj_*`）完整保留；经逐行核对 [openapi/slice-0.yaml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/openapi/slice-0.yaml#L699-L740) 与 [NoticeViews.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/domain/vo/notice/NoticeViews.java#L13-L56)，`failureCode` 仅在子表 `NotificationChannelDelivery`（`notification_channel_delivery`）暴露，**主表 `Notification` 视图与 OpenAPI 均无 `failureCode` 属性**，因此 B-4 删除主表 `notification.failure_code` 实际上**实现零对外接口破坏**。 |
| **R-6** | **不修改 `docs/01-产品需求与业务规则.md` 原文，不修改历史 `V1–V22` 迁移文件** | 全部物理变更严格通过前向迁移 **`V23`–`V28`** 演进；物理模型与 `docs/01` 概念模型差异统一在本文第十节与 `remediation-log.md` 中如实登记为本次立项决定。 |

### 1.2 只读实库勘察挖出的四大“防翻车”关键事实

在编写 DDL 之前，对 V22 开发库执行了全量只读核验，发现 **4 个直接决定迁移成败的实库事实**（若按常规直觉施工必触发失败或静默错乱）：

1. **发现一（决定 B-7B 落库形态）：`organizer_certification_current` 有 988 行无 `case` 记录**
   - 实库 `organizer` 共 **1,081 行**，`organizer_certification_current` 共 **1,063 行**，`organizer_certification_case` 共 **170 行**。
   - 在 `organizer_certification_current` 中，**978 行**为 `APPROVED_VALID` 且 `current_case_ref IS NULL`（对应 `case` 表 0 行，由 `Slice3/4/5RuntimeMySqlIT` 及 `live-*` 种子直接授予已认证状态），另有 **10 行**为 `INVALIDATED` 且 `current_case_ref IS NULL`；另有 **24 个** `organizer` 在 `occ` 无行（视作 `NOT_SUBMITTED`）。
   - **架构定案**：绝不可将 `organizer_certification_current` 硬合并进 `organizer_certification_case`（否则丢失 988 条认证效力或被迫造假案件）。**最优无损模型是将 `organizer_certification_current`（与 `organizer` 严格 1:1 的当前认证投影）吸收合入 `organizer` 主表**，既净减 1 张表、消灭 1 张 `varchar(64)` 主键表、消除 3 处 `LEFT JOIN organizer_certification_current`，又 100% 无损保留 988 条无案认证态与 24 条未提交缺省态。
2. **发现二（决定 B-7A 游标保真）：`activity_application` 持久化了 94 条 `qualification_cursor`（`transition_id`）**
   - `activity_application`（666 行）持久化存储 `subject_cursor`（114 行 `> 0`，最大 `962`，取自 `merchant_subject_certification_state_transition.transition_id` `89..965`）与 `qualification_cursor`（94 行 `> 0`，最大 `655`，取自 `merchant_qualification_certification_state_transition.transition_id` `61..658`），并在 [ActivityAdmissionServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/admission/impl/ActivityAdmissionServiceImpl.java#L461-L462) 中以 `currentCursor > app.getQualificationCursor()` 触发失效重检。
   - **架构定案**：V26 合并状态变迁表时，主体变迁 **251 行保留原 `transition_id`**（`89..965`），资质变迁 **218 行统一平移 `+ @qual_offset`**（`@qual_offset = COALESCE(MAX(subject.transition_id), 0) = 965`，迁入后为 `1026..1623`），并在同一迁移内同步执行 `UPDATE activity_application SET qualification_cursor = qualification_cursor + @qual_offset WHERE qualification_cursor > 0`。由此保证迁移前后 666 条报名的游标判定真值 **100% 数学恒等**。
3. **发现三（决定 B-5 / B-7B 零外键报错）：2026-12-02 早期测试残留 63 处跨表断链孤儿**
   - 经全量 `LEFT JOIN` 逐表核验，早期 IT 在 `SET FOREIGN_KEY_CHECKS=0` 下清理父表遗留了 2 类共 **63 处**断链（时间戳均集中在 `2026-12-02 04:24`–`06:16`）：
     - **A 类（45 行无父孤儿）**：`organizer_certification_current` 6 行（父 `organizer` 缺失）、`organizer_certification_case` 12 行（父 `organizer` 与提交账号缺失；经查 `organizer_certification_material` 引用数为 **0**）、`organizer_certification_history` 2 行（父 `organizer` 与操作账号缺失）、`food_market_application_policy` 6 行（父 `food_market` 缺失）、`food_market_lifecycle_history` 18 行（父 `food_market` 与 `audit_log` 缺失）、`food_market_publication_history` 1 行（父 `food_market` 与 `audit_log` 缺失）。
     - **B 类（18 行父在但 `audit_ref` 断链）**：`organizer_certification_history` 有 18 行归属有效组织 `org_11111111111111111111111111111111`（其 `organizer`、`case`、`actor` 均在库中有效），仅 `audit_ref` 在 `audit_log` 缺失。
   - **架构定案**：① A 类 45 行先按确定性 `event_key` 全量归档写入 `audit_log`（`action_code='HISTORICAL_ORPHAN_ARCHIVED'`，完整保留原主键、父 ref、状态与时间），对账 45/45 后再清理断链行；② B 类 18 行在 `audit_log` 中按原始 `audit_ref` / `occurred_at` / `organizer_id` / `actor_account_id` 补建 `HISTORICAL_AUDIT_STUB_RESTORED` 存根行，使该 18 行组织认证历史 **1 行不删、100% 命中 `audit_log_id` 强外键且对外返回原 `audit_ref` 逐字节不变**。
4. **发现四（决定 B-3 零缺陷回填）：`organizer_certification_material` 75 行 100% 兼容 `file_metadata` 全部约束**
   - 实库 75 行全部有唯一 `object_ref`（0 重复、0 NULL、75/75 符合 `^obj_[0-9a-f]{32}$`），75/75 `object_sha256` 为小写 64 hex，75/75 `object_mime` 为 `image/png`、大小合法，75/75 `submitted_by_account_ref` 命中 `user_account.account_id`，但在 `file_metadata` 中匹配数为 **0**（原因是 `OrganizerCertificationServiceImpl.storeOrResolve` multipart 直传分支未写入 `file_metadata`）。
   - 查证 [S3CompatibleObjectStore.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/objectstorage/S3CompatibleObjectStore.java#L54-L66) 及实库 `file_metadata` 样本，`object_key` 严格等于 `object_ref`。因此 V25 可无损回填 75 行 `file_metadata`（`lifecycle_status_code='BOUND'`、`object_key = object_ref`），关联 `file_metadata_id` 外键，并一举移除 `organizer_certification_material` 上全部 4 个冗余对象列（`object_ref`、`object_sha256`、`object_mime`、`object_size_bytes`），通过 `LEFT JOIN file_metadata` 100% 保持原接口与 VO 不变。

---

## 二、总体迁移版本规划（`V23` – `V28`）与依赖拓扑

严格遵循 Flyway 单向演进规则：**绝不修改 `V1`–`V22` 任何历史迁移文件**；按“先轻后重、先解外键依赖后合表、先合表消除冗余表再改剩余表主键”的零重复施工拓扑拆分为 **6 个独立前向版本**：

```mermaid
flowchart LR
  V22["V22 基线<br/>58 表 / 704 列"] --> V23["V23: B-1 + B-4<br/>删 ai_task_input 2 列<br/>删 notification.failure_code<br/>58 表 / 701 列"]
  V23 --> V24["V24: B-2 + B-6<br/>2 张只写不读历史表全量迁入 audit_log<br/>删 2 表（解除商户双表 2 条外键）<br/>56 表 / 678 列"]
  V24 --> V25["V25: B-3<br/>组织材料 75 对象回填 file_metadata<br/>加 file_metadata_id FK，删 4 元冗余列<br/>56 表 / 675 列"]
  V25 --> V26["V26: B-7A<br/>商户认证 4 表→2 表<br/>3 张下游表消除 XOR 双外键<br/>平移 94 条 qualification_cursor<br/>54 表 / 644 列"]
  V26 --> V27["V27: B-7B<br/>organizer_certification_current 合入 organizer<br/>删 1 表（顺带消掉 1 张 varchar 主键表）<br/>53 表 / 643 列"]
  V27 --> V28["V28: B-5<br/>剩余 9 张 varchar 主键表改 bigint 自增 PK<br/>23 处跨表 *_ref 外键全面改 bigint *_id<br/>53 表 / 652 列"]
```

| 版本与脚本文件名 | 涵盖重构项 | 依赖说明 | 表数变化 | 列数变化 |
|---|---|---|---:|---:|
| `V23__b1_b4_drop_ai_task_input_and_notification_failure_code.sql` | **B-1、B-4** | 零跨表依赖，独立清理 | `0`（58） | **`-3`**（701） |
| `V24__b2_b6_retire_write_only_merchant_history_tables.sql` | **B-2、B-6** | **先于 V26**：消除 `merchant_qualification_subject_gate_history` 挂在商户双认证表上的 2 条外键 | **`-2`**（56） | **`-23`**（678） |
| `V25__b3_organizer_material_link_file_metadata.sql` | **B-3** | **先于 V28**：先收口对象元数据至 `file_metadata`，简化 V28 组织材料表改主键 | `0`（56） | **`-3`**（675） |
| `V26__b7a_unify_merchant_certification_tables.sql` | **B-7（商户域）** | 依赖 V24 已移除 gate history 外键；4 表→2 表 + 3 下游表消 XOR | **`-2`**（54） | **`-31`**（644） |
| `V27__b7b_merge_organizer_certification_current_into_organizer.sql` | **B-7（主办方域）** | **先于 V28**：消除 `organizer_certification_current` 整张 `varchar(64)` 主键表 | **`-1`**（53） | **`-1`**（643） |
| `V28__b5_convert_varchar_pks_and_dedupe_cross_table_refs.sql` | **B-5** | 依赖 V25/V27；将剩余 9 张 `varchar(64)` 主键表一次改净，且升级 `organizer.current_case_ref`→`current_case_id` 及 23 处跨表 `*_ref` 外键 | `0`（**53**） | **`+9`**（**652**；含新增 9 个自增主键，**同时消除 23 个跨表冗余 `varchar(64) *_ref`**） |
| **合计（V22 → V28）** | **B-1 至 B-7 全部** | 6 个原子分期，每期独立对账 | **`-5` 表**（58→53） | **净 `-52` 列**（704→652） |

> **说明**：第 2 步实施时，**代码与迁移应当成对推进或分批联调**——可每落地 1–2 个版本即运行对应单测与对账 SQL，或按 `V23–V28` 一次性在事务/脚本门禁下顺序执行迁移并同步完成全量代码改造后全量回归（最终以统一后端镜像重建与全套回归通过为验收标准）。

---

## 三、逐项详细目标物理模型与迁移设计

### 3.1 B-1：`ai_task_input` 删除 `input_summary` 与 `input_sha256`（`V23`）

- **实库现状**：84 行，`input_summary` 84/84 非空（固定模板 `"认证材料 X 的最小输入摘要。"`），`input_sha256` 84/84 非空；全仓 0 处读取，用户已立项批准丢弃历史值。
- **目标表结构（6 列 → 4 列）**：保留 `ai_task_input_id`、`ai_processing_task_id`、`merchant_material_id`、`created_at` 及 `uq_ai_task_input_material`、2 条外键。
- **核心 DDL**：
  ```sql
  ALTER TABLE ai_task_input
      DROP CHECK ck_ai_task_input_sha256,
      DROP COLUMN input_summary,
      DROP COLUMN input_sha256;
  ```
- **代码同步**：
  - [AiTaskInputEntity.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/domain/entity/merchant/AiTaskInputEntity.java)：删除 `inputSummary`、`inputSha256` 字段。
  - [MerchantCertificationServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantCertificationServiceImpl.java#L545-L553)：删除 L548–L550 对 `inputSummary`、`inputSha256` 的赋值。
  - `Slice2MySqlIT.java` / `Slice2RuntimeMySqlIT.java`（如有直写 `ai_task_input` 这 2 列的 SQL，同步移除）。

### 3.2 B-4：`notification` 删除 `failure_code`（`V23`）

- **实库现状与契约核实**：
  - 实库 2,327 行 100% 为 `delivery_state_code = 'AVAILABLE'`、`failure_code IS NULL`。
  - 经核实，通道失败码已由 V17 子表 `notification_channel_delivery.failure_code` 独立承载并在 `NoticeViews.ChannelDelivery` / `openapi/slice-0.yaml:709` 暴露；**主表 `NoticeViews.Notification` 与 `openapi/slice-0.yaml:713-740` 均无 `failureCode` 属性**，前端 [NoticeView.vue](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/frontend/src/views/notice/NoticeView.vue#L340-L401) 也仅消费 `ch.failureCode` / `ch.failureReason`（子表通道对象）。
- **目标表结构（30 列 → 29 列）**：删除主表 `failure_code` 列与绑定它的 `ck_notification_failure_state`；保留 `delivery_state_code` 与 `ck_notification_delivery_state`（仍由 `NoticeServiceImpl.java:293,427` 使用），保留子表 `notification_channel_delivery.failure_code` 不动。
- **核心 DDL**：
  ```sql
  ALTER TABLE notification
      DROP CHECK ck_notification_failure_state,
      DROP COLUMN failure_code;
  ```
- **代码同步**：
  - [Notification.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/domain/entity/notice/Notification.java#L48-L49)：删除 `failureCode` 字段。
  - [NotificationRecord.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/domain/query/notice/NotificationRecord.java#L18)：删除 `failureCode` 字段。
  - [NotificationMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/notice/NotificationMapper.xml#L88)：删除 L88、L252、L346 三处主表 `n.failure_code` 查询列（**保留 L397–L433 子表 `notification_channel_delivery` 的 `failure_code` 不动**）。
  - `openapi/slice-0.yaml`、`NoticeViews.java`、`NoticeView.vue`：**0 处需改**。

### 3.3 B-2 与 B-6：下线 2 张只写不读历史表并全量迁入 `audit_log`（`V24`）

- **下线对象**：
  1. `merchant_registration_history`（10 列，实库 **47 行**，含 `history_id=6` 在 `audit_log` 无指纹匹配行，0 入向外键）；
  2. `merchant_qualification_subject_gate_history`（13 列，实库 **15 行**，0 入向外键，有 4 条出向外键挂在商户双认证表、复核表与用户表）。
- **`audit_log` 约束兼容性硬校验**（已对照 `audit_log` 全部 5 条 CHECK 与 3 条 UNIQUE 逐项核实）：
  - `audit_ref`：`^aud_[0-9a-f]{32}$` → 使用确定性 `CONCAT('aud_', MD5(CONCAT('t151_mrh_', h.history_id)))` 与 `CONCAT('aud_', MD5(CONCAT('t151_qgh_', h.history_id)))`（100% 小写 32 hex，绝不撞现有随机 UUID）；
  - `event_key`：唯一键 `uq_audit_event_key` → 使用 `CONCAT('evt_t151_mrh_', h.history_id)` 与 `CONCAT('evt_t151_qgh_', h.history_id)`；
  - `idempotency_scope` / `idempotency_key_hash`：均置 `NULL`（严格满足 `ck_audit_idempotency_pair`，且永不撞 `uq_audit_idempotency`）；
  - `request_fingerprint`：独立于幂等对约束，**可直接把 `merchant_registration_history.request_fingerprint`（含 `history_id=6`）原样带入 `audit_log.request_fingerprint`**；
  - `occurred_at <= created_at`（`ck_audit_event_time`）：令 `created_at = GREATEST(h.occurred_at, UTC_TIMESTAMP(6))`；
  - `organizer_id` / `market_id`：均置 `NULL`（商户域事件，满足 `ck_audit_scope_pair`）；
  - `reason_summary`：最长 500 字符（实测 `mrh` 最长 45 字、`qgh` 编码串约 160 字，用 `LEFT(..., 500)` 兜底防溢出）。
- **逐列无损映射表**：

  1. **`merchant_registration_history`（47 行）→ `audit_log`**：

  | `audit_log` 列 | 来源映射表达式 | 说明 |
  |---|---|---|
  | `audit_ref` | `CONCAT('aud_', MD5(CONCAT('t151_mrh_', h.history_id)))` | 确定性防冲突 |
  | `event_key` | `CONCAT('evt_t151_mrh_', h.history_id)` | 全局唯一可追溯原 `history_id` |
  | `actor_kind_code` | `CASE WHEN h.actor_account_id IS NULL THEN 'SYSTEM' ELSE 'HUMAN' END` | 实库 47/47 非空均为 `'HUMAN'` |
  | `actor_account_id` | `h.actor_account_id` | 完整保留 |
  | `actor_role_code` | `NULL` | 历史表无角色列 |
  | `action_code` | `'MERCHANT_REGISTRATION_HISTORY_ARCHIVED'` | 与现有在线审计事件区分，避免业务重放误判 |
  | `target_type_code` | `'MERCHANT_REGISTRATION'` | 指向商户注册域 |
  | `target_ref` | `m.merchant_ref`（`JOIN merchant m ON m.merchant_id = h.merchant_id`） | 对外商户 ref |
  | `result_code` | `h.to_status_code` | 精确保存变迁后状态 |
  | `reason_code` | `h.event_reason_code` | 精确保存事件原因码 |
  | `reason_summary` | `LEFT(CONCAT('historyId=', h.history_id, ';from=', COALESCE(h.from_status_code, 'NONE'), ';to=', h.to_status_code, IF(h.reason_summary IS NOT NULL AND h.reason_summary <> '', CONCAT(';note=', h.reason_summary), '')), 500)` | 零丢失保存原起止态与摘要 |
  | `request_id` | `h.request_id` | 完整保留 |
  | `request_fingerprint` | `h.request_fingerprint` | **完整保留全部 47 条指纹（含 `history_id=6`）** |
  | `result_resource_type` | `'MERCHANT'` | |
  | `result_resource_ref` | `m.merchant_ref` | |
  | `occurred_at` | `h.occurred_at` | 原发生时间 |
  | `created_at` | `GREATEST(h.occurred_at, UTC_TIMESTAMP(6))` | 满足 `ck_audit_event_time` |

  2. **`merchant_qualification_subject_gate_history`（15 行）→ `audit_log`**：

  | `audit_log` 列 | 来源映射表达式 | 说明 |
  |---|---|---|
  | `audit_ref` | `CONCAT('aud_', MD5(CONCAT('t151_qgh_', h.history_id)))` | 确定性防冲突 |
  | `event_key` | `CONCAT('evt_t151_qgh_', h.history_id)` | 全局唯一可追溯原 `history_id` |
  | `actor_kind_code` | `CASE WHEN h.source_code = 'SYSTEM' THEN 'SYSTEM' ELSE 'HUMAN' END` | 精确映射来源 |
  | `actor_account_id` | `h.actor_account_id` | 完整保留 |
  | `actor_role_code` | `CASE WHEN h.source_code = 'PLATFORM_CERT_REVIEWER' THEN 'PLATFORM_CERT_REVIEWER' ELSE NULL END` | 保留审核员来源语义 |
  | `action_code` | `'MERCHANT_QUALIFICATION_SUBJECT_GATE_CHANGED'` | 与未来新运行期事件统一 action_code |
  | `target_type_code` | `'MERCHANT_QUALIFICATION_CERTIFICATION'` | 指向受影响的资质认证 |
  | `target_ref` | `q.qualification_cert_ref`（`JOIN merchant_qualification_certification q`） | 保留对外 `qcert_*` |
  | `result_code` | `h.gate_after_code` | `CLEAR` / `SUBJECT_INVALID_SUSPENDED` / `SUBJECT_RECHECK_REQUIRED` |
  | `reason_code` | `h.reason_code` | 原门禁原因码 |
  | `reason_summary` | `LEFT(CONCAT('historyId=', h.history_id, ';gate=', h.gate_before_code, '->', h.gate_after_code, ';trigger=', h.trigger_code, ';subjectRef=', s.subject_cert_ref, ';subjectVer=', h.subject_certification_version, IF(r.review_ref IS NOT NULL, CONCAT(';reviewRef=', r.review_ref), '')), 500)` | 100% 无损保留前后门禁、触发器、主体 ref/版本与关联复核 ref |
  | `request_id` | `h.request_id` | 完整保留 |
  | `result_resource_type` | `'MERCHANT_SUBJECT_CERTIFICATION'` | 关联触发来源主体轨 |
  | `result_resource_ref` | `s.subject_cert_ref`（`JOIN merchant_subject_certification s`） | 保留对外 `scert_*` |
  | `occurred_at` | `h.occurred_at` | 原发生时间 |
  | `created_at` | `GREATEST(h.occurred_at, UTC_TIMESTAMP(6))` | 满足 `ck_audit_event_time` |

- **删表 DDL（须在同脚本内 `INSERT INTO audit_log` 后执行）**：
  ```sql
  DROP TABLE merchant_qualification_subject_gate_history;
  DROP TABLE merchant_registration_history;
  ```
- **运行期代码改造（确保未来事件继续不可覆写追溯）**：
  - 删除 `MerchantRegistrationHistoryEntity`、`MerchantRegistrationHistoryMapper`、`QualificationSubjectGateHistoryEntity`、`QualificationSubjectGateHistoryMapper` 四个类。
  - [MerchantRegistrationGovernanceServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantRegistrationGovernanceServiceImpl.java#L134-L162)：L157 已有 `requiredAuditService.record(...)`（涵盖状态与 `reasonCode`/`requestFingerprint`），仅需在 `reasonSummary` 中补充 `from->to` 语义并删除对 `historyMapper` 的注入与插入。
  - [MerchantCertificationServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantCertificationServiceImpl.java)：
    - 全部注册路径（L284、L326、L1141、L1144、L1441、L1641）：逐点核对是否均已写 `requiredAuditService.record(...)`；对同一请求内可能发生两段状态跃迁的路径（如 L1141 `UNIFIED_ONBOARDING_SUBMITTED` → L1144 `IDENTITY_OWNERSHIP_DISPUTED`），保留主审计记录并把状态跃迁摘要写入 `reasonSummary`（或追加独立无幂等键的审计事件），移除 `registrationHistoryMapper` 依赖与 `appendRegistrationHistory`。
    - 全部单向联动门禁变更路径（L730 `MANUAL_RECHECK`、L2238 `SUBJECT_INVALIDATED`、L2264 `SUBJECT_RECOVERED`）：将 `appendGateHistory(...)` 内部实现由插旧表改写为调用 `requiredAuditService.record(...)` 写入 `audit_log`（`actionCode = "MERCHANT_QUALIFICATION_SUBJECT_GATE_CHANGED"`、`targetTypeCode = "MERCHANT_QUALIFICATION_CERTIFICATION"`、`targetRef = qualification.getCertificationRef()`、`resultCode = after`、`reasonCode = reasonCode`、`reasonSummary = "gate=" + before + "->" + after + ";trigger=" + trigger + ";subjectRef=" + subjectRef + ";subjectVer=" + subjectVersion + ...`、`idempotencyScope/KeyHash = null`），彻底去除 `gateHistoryMapper` 依赖！
  - `Slice2MySqlIT.java`、`Slice2RuntimeMySqlIT.java`、`S3CompatibleObjectStoreIT.java`、`MerchantCertificationClosureTest.java`：同步移除对旧 2 张表的清理/断言/构造器参数，改为校验 `audit_log` 对应 `action_code` 记录。

### 3.4 B-3：`organizer_certification_material` 收口至 `file_metadata` 外键体系（`V25`）

- **迁移步骤（单脚本顺序执行）**：
  1. **历史 75 个对象幂等回填至 `file_metadata`**：
     ```sql
     INSERT INTO file_metadata (
         owner_account_id, object_ref, object_key, object_mime,
         object_size_bytes, object_sha256, lifecycle_status_code,
         created_at, updated_at, version
     )
     SELECT ua.account_id,
            ocm.object_ref,
            ocm.object_ref AS object_key,
            ocm.object_mime,
            ocm.object_size_bytes,
            LOWER(ocm.object_sha256),
            'BOUND',
            ocm.submitted_at,
            ocm.submitted_at,
            0
     FROM organizer_certification_material ocm
     INNER JOIN user_account ua ON ua.account_ref = ocm.submitted_by_account_ref
     LEFT JOIN file_metadata fm ON fm.object_ref = ocm.object_ref
     WHERE ocm.object_ref IS NOT NULL
       AND fm.file_metadata_id IS NULL;
     ```
  2. **加 `file_metadata_id` 外键列并全量回填**：
     ```sql
     ALTER TABLE organizer_certification_material
         ADD COLUMN file_metadata_id BIGINT NULL AFTER material_version;

     UPDATE organizer_certification_material ocm
     INNER JOIN file_metadata fm ON fm.object_ref = ocm.object_ref
     SET ocm.file_metadata_id = fm.file_metadata_id
     WHERE ocm.object_ref IS NOT NULL;
     ```
  3. **删 3 条旧对象 CHECK + 删 4 个冗余元数据列 + 建索引与外键**：
     ```sql
     ALTER TABLE organizer_certification_material
         DROP CHECK chk_org_cert_material_object_metadata,
         DROP CHECK chk_org_cert_material_object_ref,
         DROP CHECK chk_org_cert_material_sha256,
         DROP COLUMN object_ref,
         DROP COLUMN object_sha256,
         DROP COLUMN object_mime,
         DROP COLUMN object_size_bytes,
         ADD KEY idx_org_cert_material_file (file_metadata_id),
         ADD CONSTRAINT fk_org_cert_material_file_metadata
             FOREIGN KEY (file_metadata_id) REFERENCES file_metadata (file_metadata_id);
     ```
- **目标表结构（V25 后 10 列；V28 改主键后 11 列）**：
  - `file_metadata_id` 允许 `NULL`，完美兼容仅提交 `structured_facts` 无附件材料的场景；有附件时严格指向 `file_metadata`，由 `file_metadata` 的 7 条既有 CHECK 统一守卫格式、MIME、大小（1..10MB）和 SHA-256。
- **代码同步**：
  - [OrganizerCertificationMaterial.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/domain/entity/organization/OrganizerCertificationMaterial.java)：新增 `fileMetadataId` 字段；保留 `objectRef`、`objectSha256`、`objectMime`、`objectSizeBytes` 作为只读查询投影字段（由 Mapper `LEFT JOIN file_metadata` 填充），对外 `OrganizerCertificationViews.MaterialMetadata` 与 `authorizeMaterial` 零变化！
  - [OrganizerCertificationMaterialMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/organization/OrganizerCertificationMaterialMapper.xml)：
    - `insert`：改为仅写入 `file_metadata_id`（移除 4 个已删对象列）；
    - `listByCase` / `selectByRefAndOrganizer`：`LEFT JOIN file_metadata fm ON fm.file_metadata_id = m.file_metadata_id`，输出 `fm.object_ref, fm.object_sha256, fm.object_mime, fm.object_size_bytes`；
    - `countByOrganizerAndObjectRef`：改为 `INNER JOIN file_metadata fm ON fm.file_metadata_id = m.file_metadata_id WHERE ... AND fm.object_ref = #{objectRef}`。
  - [OrganizerCertificationServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/organization/impl/OrganizerCertificationServiceImpl.java#L415-L504)：
    - `storeOrResolve` 返回携带 `fileMetadataId` 的记录（例如 `ResolvedMaterialObject(Long fileMetadataId, PrivateObjectStore.StoredObject stored)`）：
      - **multipart 上传分支**：调用 `objectStore().put(...)` 成功后，立即向 `file_metadata` 插入一行（`ownerAccountId = principal.accountId()`、`objectRef = stored.objectRef()`、`objectKey = stored.objectRef()`、`objectMime = stored.mime()`、`objectSizeBytes = stored.sizeBytes()`、`objectSha256 = stored.sha256().toLowerCase()`、`lifecycleStatusCode = "BOUND"`、`createdAt = now`、`updatedAt = now`、`version = 0L`），拿到自增 `fileMetadataId`；
      - **复用本组织既有 `objectRef` 分支**：通过 `fileMetadataMapper.selectByObjectRef(objectRef)` 拿到 `fileMetadataId`（并在 `headAndValidate` 校验一致）；
      - **绑定新上传 `objectRef` 分支**：已有 `ownedFile` 直接取 `ownedFile.getId()`（并 `markBound`）。
    - `toMaterial`：仅设置 `material.setFileMetadataId(resolved.fileMetadataId())`。
  - `FileMetadataMapper.java`：新增 `selectByObjectRef(String objectRef)`（如尚未存在）。

### 3.5 B-7A：商户认证域物理合并（4 表 → 2 表 + 3 下游表消 XOR）（`V26`）

#### 3.5.1 目标表 1：`merchant_certification`（27 列，替代 `merchant_subject_certification` 20 列 + `merchant_qualification_certification` 26 列）

```sql
CREATE TABLE merchant_certification (
    certification_id                         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '内部认证主键',
    certification_ref                        VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '对外认证引用（scert_* / qcert_*）',
    merchant_id                              BIGINT       NOT NULL COMMENT '所属商户主键',
    cert_kind_code                           VARCHAR(16)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '认证轨类型：SUBJECT / QUALIFICATION',
    certification_version                    BIGINT       NOT NULL COMMENT '轨内单调版本号（主体/资质各自独立递增）',
    current_marker                           TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '当前轨有效版本标记：1当前/0历史',
    current_slot                             TINYINT(1)   GENERATED ALWAYS AS (CASE WHEN current_marker = 1 THEN 1 ELSE NULL END) STORED COMMENT '当前轨唯一槽位（配合merchant_id+cert_kind_code保证双轨独立唯一当前行）',
    current_effect_status_code               VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '当前效力态：NOT_SUBMITTED/APPROVED_VALID/REJECTED/INVALIDATED',
    process_kind_code                        VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '当前办理类型：FIRST/CORRECTION/NORMAL_UPDATE/REAUTHENTICATION',
    origin_process_kind_code                 VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '原始发起类型',
    process_status_code                      VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '办理进度：IN_REVIEW/CORRECTION_REQUIRED/CLOSED',
    decision_code                            VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '结论码：CORRECTION_REQUIRED/APPROVED/REJECTED',
    decision_reason                          VARCHAR(500) NULL COMMENT '审核结论说明',
    decided_by_account_id                    BIGINT       NULL COMMENT '审核决定账户主键',
    decided_at                               DATETIME(6)  NULL COMMENT '审核决定时间',
    invalidation_reason_code                 VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '失效原因：EXPIRED/REVOKED/SUBSTANTIVE_CHANGE',
    effective_at                             DATETIME(6)  NULL COMMENT '效力生效时间',
    expires_at                               DATETIME(6)  NULL COMMENT '效力到期时间',
    subject_applicability_gate_code          VARCHAR(40)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'CLEAR' COMMENT '仅QUALIFICATION轨使用：主体失效单向联动门禁态',
    subject_gate_changed_at                  DATETIME(6)  NULL COMMENT '仅QUALIFICATION轨使用：门禁最近变更时间',
    subject_gate_reason_code                 VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '仅QUALIFICATION轨使用：门禁变更原因码',
    subject_gate_subject_certification_version BIGINT     NULL COMMENT '仅QUALIFICATION轨使用：触发门禁的主体认证版本号',
    subject_gate_last_reviewed_at            DATETIME(6)  NULL COMMENT '仅QUALIFICATION轨使用：人工复核清除门禁时间',
    subject_gate_last_reviewed_by_account_id BIGINT       NULL COMMENT '仅QUALIFICATION轨使用：人工复核清除门禁审核员',
    created_at                               DATETIME(6)  NOT NULL COMMENT '创建时间',
    updated_at                               DATETIME(6)  NOT NULL COMMENT '更新时间',
    version                                  BIGINT       NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (certification_id),
    UNIQUE KEY uq_merchant_cert_ref (certification_ref),
    UNIQUE KEY uq_merchant_cert_current (merchant_id, cert_kind_code, current_slot),
    UNIQUE KEY uq_merchant_cert_version (merchant_id, cert_kind_code, certification_version),
    KEY ix_merchant_cert_kind_status (cert_kind_code, current_effect_status_code, process_status_code, updated_at),
    KEY ix_merchant_cert_gate (cert_kind_code, subject_applicability_gate_code, subject_gate_changed_at),
    KEY fk_merchant_cert_decider (decided_by_account_id),
    KEY fk_merchant_cert_gate_reviewer (subject_gate_last_reviewed_by_account_id),
    CONSTRAINT fk_merchant_cert_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (merchant_id),
    CONSTRAINT fk_merchant_cert_decider FOREIGN KEY (decided_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_merchant_cert_gate_reviewer FOREIGN KEY (subject_gate_last_reviewed_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_cert_kind CHECK (cert_kind_code IN ('SUBJECT', 'QUALIFICATION')),
    CONSTRAINT ck_merchant_cert_ref_format CHECK (
        (cert_kind_code = 'SUBJECT' AND REGEXP_LIKE(certification_ref, '^scert_[0-9a-f]{32}$'))
        OR (cert_kind_code = 'QUALIFICATION' AND REGEXP_LIKE(certification_ref, '^qcert_[0-9a-f]{32}$'))
    ),
    CONSTRAINT ck_merchant_cert_current_marker CHECK (current_marker IN (0, 1)),
    CONSTRAINT ck_merchant_cert_effect CHECK (current_effect_status_code IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')),
    CONSTRAINT ck_merchant_cert_process_kind CHECK (process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')),
    CONSTRAINT ck_merchant_cert_origin_process_kind CHECK (origin_process_kind_code IS NULL OR origin_process_kind_code IN ('FIRST', 'NORMAL_UPDATE', 'REAUTHENTICATION')),
    CONSTRAINT ck_merchant_cert_process_status CHECK (process_status_code IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')),
    CONSTRAINT ck_merchant_cert_decision CHECK (decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_merchant_cert_invalidation CHECK (invalidation_reason_code IS NULL OR invalidation_reason_code IN ('EXPIRED', 'REVOKED', 'SUBSTANTIVE_CHANGE')),
    CONSTRAINT ck_merchant_cert_gate CHECK (subject_applicability_gate_code IN ('CLEAR', 'SUBJECT_INVALID_SUSPENDED', 'SUBJECT_RECHECK_REQUIRED')),
    CONSTRAINT ck_merchant_cert_subject_gate_scope CHECK (
        cert_kind_code = 'QUALIFICATION'
        OR (
            subject_applicability_gate_code = 'CLEAR'
            AND subject_gate_changed_at IS NULL
            AND subject_gate_reason_code IS NULL
            AND subject_gate_subject_certification_version IS NULL
            AND subject_gate_last_reviewed_at IS NULL
            AND subject_gate_last_reviewed_by_account_id IS NULL
        )
    ),
    CONSTRAINT ck_merchant_cert_gate_details CHECK (
        (subject_applicability_gate_code = 'CLEAR'
            AND subject_gate_changed_at IS NULL
            AND subject_gate_reason_code IS NULL
            AND subject_gate_subject_certification_version IS NULL)
        OR (subject_applicability_gate_code <> 'CLEAR'
            AND subject_gate_changed_at IS NOT NULL
            AND subject_gate_reason_code IN ('SUBJECT_CERT_INVALIDATED', 'SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED', 'MANUAL_RECHECK')
            AND subject_gate_subject_certification_version IS NOT NULL)
    ),
    CONSTRAINT ck_merchant_cert_gate_review CHECK (
        (subject_gate_last_reviewed_at IS NULL AND subject_gate_last_reviewed_by_account_id IS NULL)
        OR (subject_gate_last_reviewed_at IS NOT NULL AND subject_gate_last_reviewed_by_account_id IS NOT NULL)
    ),
    CONSTRAINT ck_merchant_cert_time_order CHECK (expires_at IS NULL OR effective_at IS NULL OR effective_at <= expires_at),
    CONSTRAINT ck_merchant_cert_row_time CHECK (created_at <= updated_at),
    CONSTRAINT ck_merchant_cert_version CHECK (certification_version > 0 AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商户统一认证表（以cert_kind_code严格区分主体/资质双轨）';
```

#### 3.5.2 目标表 2：`merchant_certification_state_transition`（9 列，替代 2 张镜像变迁表共 18 列）

```sql
CREATE TABLE merchant_certification_state_transition (
    transition_id        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '变迁主键（同时充当准入重检单调游标）',
    certification_id     BIGINT       NOT NULL COMMENT '关联商户认证主键',
    state_dimension_code VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'EFFECTIVENESS / PROCESSING_PROGRESS',
    from_state_code      VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_state_code        VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code          VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id     BIGINT       NULL,
    request_id           VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (transition_id),
    KEY ix_merchant_cert_transition (certification_id, transition_id),
    KEY fk_merchant_cert_transition_actor (actor_account_id),
    CONSTRAINT fk_merchant_cert_transition_cert FOREIGN KEY (certification_id) REFERENCES merchant_certification (certification_id),
    CONSTRAINT fk_merchant_cert_transition_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_cert_transition_dimension CHECK (state_dimension_code IN ('EFFECTIVENESS', 'PROCESSING_PROGRESS')),
    CONSTRAINT ck_merchant_cert_transition_change CHECK (from_state_code IS NULL OR from_state_code <> to_state_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商户统一认证状态变迁记录';
```

#### 3.5.3 数据无损迁入与 ID/游标确定性映射规则（V26 核心算法）

1. **主表迁入（595 + 584 = 1,179 行）**：
   - 先插入全部 `merchant_subject_certification`（595 行，`cert_kind_code='SUBJECT'`），`certification_ref = subject_cert_ref`、`subject_applicability_gate_code = 'CLEAR'`、其余 5 个门禁细节列置 `NULL`（新分配自增 `certification_id` 或保留原 `subject_certification_id`；因 `certification_ref` 全局唯一，**后续回填一律通过 `certification_ref` 精确关联，彻底解耦旧 ID 值！**）。
   - 再插入全部 `merchant_qualification_certification`（584 行，`cert_kind_code='QUALIFICATION'`），`certification_ref = qualification_cert_ref`，原样迁入 6 个单向联动门禁列。
2. **变迁表迁入与 `activity_application` 游标保真平移（251 + 218 = 469 行）**：
   ```sql
   SET @qual_offset = COALESCE((SELECT MAX(transition_id) FROM merchant_subject_certification_state_transition), 0);

   -- 1) 主体变迁保留原 transition_id，保证 activity_application.subject_cursor 零变更
   INSERT INTO merchant_certification_state_transition (
       transition_id, certification_id, state_dimension_code, from_state_code,
       to_state_code, reason_code, actor_account_id, request_id, occurred_at
   )
   SELECT t.transition_id, mc.certification_id, t.state_dimension_code, t.from_state_code,
          t.to_state_code, t.reason_code, t.actor_account_id, t.request_id, t.occurred_at
   FROM merchant_subject_certification_state_transition t
   INNER JOIN merchant_subject_certification s ON s.subject_certification_id = t.subject_certification_id
   INNER JOIN merchant_certification mc ON mc.certification_ref = s.subject_cert_ref;

   -- 2) 资质变迁整体平移 +@qual_offset，严防 ID 冲突且严格保序
   INSERT INTO merchant_certification_state_transition (
       transition_id, certification_id, state_dimension_code, from_state_code,
       to_state_code, reason_code, actor_account_id, request_id, occurred_at
   )
   SELECT t.transition_id + @qual_offset, mc.certification_id, t.state_dimension_code, t.from_state_code,
          t.to_state_code, t.reason_code, t.actor_account_id, t.request_id, t.occurred_at
   FROM merchant_qualification_certification_state_transition t
   INNER JOIN merchant_qualification_certification q ON q.qualification_certification_id = t.qualification_certification_id
   INNER JOIN merchant_certification mc ON mc.certification_ref = q.qualification_cert_ref;

   -- 3) 同步平移 activity_application.qualification_cursor（仅 > 0 的 94 行）
   UPDATE activity_application
   SET qualification_cursor = qualification_cursor + @qual_offset
   WHERE qualification_cursor > 0;
   ```
   *(注：MySQL InnoDB 显式插入主键后会自动推进表 `AUTO_INCREMENT` 至 `MAX(transition_id) + 1`，迁移后通过校验确认 `AUTO_INCREMENT > MAX(transition_id)`。)*
3. **3 张下游表消除双外键 XOR 反模式**：
   - **`merchant_certification_material`（790 行：主体 94 + 资质 696）**：
     - `ADD COLUMN certification_id BIGINT NULL AFTER material_ref`；
     - 用 `LEFT JOIN merchant_subject_certification s` + `LEFT JOIN merchant_qualification_certification q` + `INNER JOIN merchant_certification mc ON mc.certification_ref = COALESCE(s.subject_cert_ref, q.qualification_cert_ref)` 一次全量回填 790 行；
     - `MODIFY COLUMN certification_id BIGINT NOT NULL`；
     - 删除 `ck_merchant_material_owner`、外键 `fk_merchant_material_subject` / `fk_merchant_material_qualification`、唯一键 `uq_subject_material_version` / `uq_qualification_material_version`、旧列 `subject_certification_id` / `qualification_certification_id`；
     - 新增 `UNIQUE KEY uq_merchant_material_version (certification_id, material_code, material_version)` 与 `FOREIGN KEY fk_merchant_material_cert (certification_id) REFERENCES merchant_certification (certification_id)`。
   - **`merchant_certification_review`（99 行：主体 52 + 资质 47）**：
     - 同上新增并回填 `certification_id NOT NULL`；
     - 删除 `ck_merchant_review_owner`、外键 `fk_merchant_review_subject` / `fk_merchant_review_qualification`、索引 `ix_merchant_review_subject` / `ix_merchant_review_qualification`、旧 2 列；
     - 新增 `KEY ix_merchant_review_cert (certification_id, created_at)` 与 `FOREIGN KEY fk_merchant_review_cert (certification_id) REFERENCES merchant_certification (certification_id)`。
   - **`ai_processing_task`（103 行：主体 38 + 资质 65）**：
     - 同上新增并回填 `certification_id NOT NULL`；
     - 删除 `ck_ai_task_owner`、外键 `fk_ai_task_subject` / `fk_ai_task_qualification`、索引 `ix_ai_task_subject` / `ix_ai_task_qualification`、旧 2 列；
     - 新增 `KEY ix_ai_task_cert (certification_id, task_status_code, created_at)` 与 `FOREIGN KEY fk_ai_task_cert (certification_id) REFERENCES merchant_certification (certification_id)`。
4. **删除旧 4 表（先子后父）**：
   ```sql
   DROP TABLE merchant_subject_certification_state_transition;
   DROP TABLE merchant_qualification_certification_state_transition;
   DROP TABLE merchant_subject_certification;
   DROP TABLE merchant_qualification_certification;
   ```
5. **双轨语义负向验证清单（第 2 步与第 3 步必验）**：
   - 同一商户可同时持有 `cert_kind_code='SUBJECT', current_marker=1` 与 `cert_kind_code='QUALIFICATION', current_marker=1` 两条当前行，但同轨插第 2 条 `current_marker=1` 必须被 `uq_merchant_cert_current` 拦截（`1062`）。
   - 向 `cert_kind_code='SUBJECT'` 写入非 `'CLEAR'` 的 `subject_applicability_gate_code` 或非空门禁字段必须被 `ck_merchant_cert_subject_gate_scope` 拦截（`3819`）。
   - 向 `cert_kind_code='SUBJECT'` 写入 `qcert_*` 或向 `QUALIFICATION` 写入 `scert_*` 必须被 `ck_merchant_cert_ref_format` 拦截（`3819`）。
   - 主体失效联动资质门禁 `CLEAR -> SUBJECT_INVALID_SUSPENDED`、主体恢复联动 `SUBJECT_RECHECK_REQUIRED`、人工复核清除门禁 `-> CLEAR` 完整链路保持不变，且每次变迁在 `audit_log` 生成 `MERCHANT_QUALIFICATION_SUBJECT_GATE_CHANGED` 不可覆写记录。

### 3.6 B-7B：主办方认证当前投影合入 `organizer` 主表（`V27`）

- **合并目标**：消除 `organizer_certification_current`（10 列，1:1 冗余投影表 + `varchar(64)` 主键），将其 9 个有效认证投影列直接合入 `organizer` 主表（7 列 → 16 列），**`organizer_certification_case` / `material` / `history` 仍独立承担案件、材料与效力历史职责**。
- **合并前先处置 6 行早期孤儿**：
  - 将 `organizer_certification_current` 中 `NOT EXISTS (SELECT 1 FROM organizer o WHERE o.organizer_ref = occ.organizer_ref)` 的 **6 行**（全为 `2026-12-02 04:24/06:16` 早期 IT 残渣）确定性归档写入 `audit_log`（`event_key = CONCAT('evt_t151_orphan_occ_', occ.organizer_ref)`、`audit_ref = CONCAT('aud_', MD5(CONCAT('t151_orphan_occ_', occ.organizer_ref)))`、`action_code = 'HISTORICAL_ORPHAN_ARCHIVED'`、`target_type_code = 'ORGANIZER_CERTIFICATION_CURRENT'`、`target_ref = occ.organizer_ref`、`reason_summary` 完整记录状态、case_ref、cert_ref、有效期与 updated_at）。
- **`organizer` 新增 9 列精确定义（严格保留原 `cert_version` 乐观锁隔离！）**：

| 新增列名 | 类型与默认值 | 对应原 `organizer_certification_current` 列 | 说明 |
|---|---|---|---|
| `cert_effect_status` | `VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'NOT_SUBMITTED'` | `current_effect_status` | 24 个原无 `occ` 行的组织天然为 `'NOT_SUBMITTED'` |
| `current_certification_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL` | `current_certification_ref` | 有效/曾有效认证证书 ref（`cert_*`） |
| `current_case_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL` | `current_case_ref` | **过渡列，将在 V28 升级为 `current_case_id BIGINT NULL FK -> organizer_certification_case(case_id)`** |
| `cert_valid_from` | `DATETIME(6) NULL` | `current_valid_from` | 有效期起 |
| `cert_valid_until` | `DATETIME(6) NULL` | `current_valid_until` | 有效期止 |
| `cert_process_kind` | `VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL` | `process_kind` | 当前过程类型 |
| `cert_process_status` | `VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL` | `process_status` | 当前过程进度 |
| `cert_version` | `BIGINT UNSIGNED NOT NULL DEFAULT 0` | `version` | **独立认证乐观锁版本号**，与 `organizer.version` 彻底隔离，防止改组织名串扰认证 `expectedVersion`！ |
| `cert_updated_at` | `DATETIME(6) NULL` | `updated_at` | 独立认证状态更新时间（无损保留 1,057 行历史更新时间） |

- **索引与 CHECK（完整平移原 5 条 CHECK + 1 条索引）**：
  - `KEY ix_organizer_cert_status (cert_effect_status, cert_process_kind, cert_process_status)`
  - `chk_organizer_cert_effect_status`：`cert_effect_status IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')`
  - `chk_organizer_cert_version`：`cert_version >= 0`
  - `chk_organizer_cert_process_kind`：`cert_process_kind IS NULL OR cert_process_kind IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')`
  - `chk_organizer_cert_process_status`：`cert_process_status IS NULL OR cert_process_status IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')`
  - `chk_organizer_cert_process_pair`：`(cert_process_kind IS NULL AND cert_process_status IS NULL) OR (cert_process_kind IS NOT NULL AND cert_process_status IS NOT NULL)`
- **回填与删表**：
  - `UPDATE organizer o INNER JOIN organizer_certification_current occ ON occ.organizer_ref = o.organizer_ref SET ...`（精准命中 **1,057 行**；另 24 行保留 `'NOT_SUBMITTED'`、`cert_version = 0`）。
  - 核对无误后 `DROP TABLE organizer_certification_current`。
- **代码同步**：
  - 保留 `OrganizerCertificationCurrentMapper` 接口（可保留类名或并入 `OrganizerMapper`，**建议保留接口名与 `OrganizerCertificationCurrent` 查询模型以最小化业务 Service 与单测波及**），将 [OrganizerCertificationCurrentMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/organization/OrganizerCertificationCurrentMapper.xml) 全部 SQL 改为直接读写 `organizer` 表的 `cert_*` 列：
    - `selectByOrganizerRef` / `selectByOrganizerRefForUpdate`：从 `organizer` 查询（且**不再出现 `current == null` 需额外 `insert` 的伪分支**——组织创建时即天然携带 `NOT_SUBMITTED / cert_version = 0`，`OrganizerCertificationServiceImpl.submit` 移除 `insert` 分支直接 `update` 即可！）；
    - `update`：`UPDATE organizer SET cert_effect_status=..., ..., cert_version=#{item.version}, cert_updated_at=#{item.updatedAt} WHERE organizer_ref=#{item.organizerRef} AND cert_version=#{expectedVersion}`；
    - `listGovernance`：单表直查 `FROM organizer o`（彻底消灭 `LEFT JOIN organizer_certification_current`！）。
  - [FoodMarketMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/market/FoodMarketMapper.xml#L85) 与 [MarketCloseoutMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/closeout/MarketCloseoutMapper.xml#L27)：移除 `JOIN organizer_certification_current`，直接读取 `o.cert_effect_status` / `o.cert_valid_until`。
  - `Slice3/4/5RuntimeMySqlIT`、`OrganizerCertificationCaseIT`、`live-admission.test.js:32`、`live-onsite.test.js:36`：原向 `organizer_certification_current` 执行 `INSERT` 的种子改为直接 `UPDATE organizer SET cert_effect_status=..., ...` 或在 `INSERT INTO organizer` 中直接指定列。

### 3.7 B-5：10 张 `varchar(64)` 主键表改 `bigint AUTO_INCREMENT` 主键 + 外键重建 + 跨表冗余 `*_ref` 清理（`V28`）

#### 3.7.1 10 张 `varchar(64)` 主键表完整处置清单与拓扑改造顺序

> 注：`organizer_certification_current`（10 张之一）已在 V27 并入 `organizer` 消除；V28 严格按 **“先归档/修复历史断链 → 先父表后子表改造 → 升级关联表外键 → 清理跨表冗余 `*_ref`”** 顺序改造剩余 **9 张 `varchar(64)` 主键表**及 3 张关联子表（`participation_publication_history`、`market_end_check`、`organizer.current_case_ref`）。

**前置步骤（V28 第 0 步：零丢失处置剩余 57 处早期历史断链）**：
1. 归档并清理 **39 行无父孤儿**至 `audit_log`（`action_code='HISTORICAL_ORPHAN_ARCHIVED'`，每行确定性 `event_key` / `audit_ref`）：
   - `organizer_certification_history` 中 `organizer_ref` 不存在的 **2 行**；
   - `organizer_certification_case` 中 `organizer_ref` 不存在的 **12 行**（已核实 0 条 `material` 引用）；
   - `food_market_application_policy` 中 `market_ref` 不存在的 **6 行**；
   - `food_market_lifecycle_history` 中 `market_ref` 不存在的 **18 行**；
   - `food_market_publication_history` 中 `market_ref` 不存在的 **1 行**。
2. 补齐 **18 条 `audit_log` 历史存根**（针对有效组织 `org_11111111111111111111111111111111` 在 `organizer_certification_history` 中缺失父 `audit_log` 的 18 行）：
   - 原样使用 `h.audit_ref`、`event_key = CONCAT('evt_t151_stub_och_', h.history_ref)`、`actor_kind_code='HUMAN'`、`actor_account_id = ua.account_id`、`organizer_id = o.organizer_id`、`action_code = 'HISTORICAL_AUDIT_STUB_RESTORED'`、`target_type_code = 'ORGANIZER_CERTIFICATION_HISTORY'`、`target_ref = h.history_ref`、`result_code = h.to_effect_status`、`reason_code = h.reason_code`、`occurred_at = h.occurred_at`、`created_at = GREATEST(h.occurred_at, UTC_TIMESTAMP(6))`。

**拓扑改造明细（顺序 1–9，不可颠倒！）**：

| 序号 | 表名（行数） | 原 PK（`varchar(64)`） | 目标 PK（`bigint AUTO_INCREMENT`） | 自身外部 `*_ref`（**保留 UNIQUE**） | 清理的跨表冗余 `*_ref` → 替换为 `bigint` FK | 须解绑并重建的约束与索引 |
|---:|---|---|---|---|---|---|
| *(V27已消)* | `organizer_certification_current` | `organizer_ref` | *(已在 V27 合并入 `organizer`)* | — | — | — |
| **1** | `participation_publication` (23)<br>+ 子表 `participation_publication_history` (119) | `publication_ref` | `publication_id` | 保留 `publication_ref` (`uq_participation_publication_ref`) | 子表 `participation_publication_history`：**删 `publication_ref`** → 改 `publication_id BIGINT NOT NULL` (`FK -> participation_publication.publication_id`) | ① 父表先加 `UNIQUE(publication_ref)` 再换 PK；② 子表回填 `publication_id` 后删 `fk_publication_history`、`uq_publication_history_version(publication_ref, version)` 与 `publication_ref` 列，重建 `uq_publication_history_version(publication_id, version)` 与 `fk_publication_history(publication_id)` |
| **2** | `organizer_certification_case` (170-12=158)<br>+ 更新 `organizer.current_case_ref` | `case_ref` | `case_id` | 保留 `case_ref` (`uq_org_cert_case_ref`) | 本表 **删 4 列**：`organizer_ref`→`organizer_id`、`submitted_by_account_ref`→`submitted_by_account_id`、`decided_by_account_ref`→`decided_by_account_id`、`source_case_ref`→`source_case_id`；`organizer` 表 **删 `current_case_ref`**→`current_case_id` | ① 先加 `UNIQUE(case_ref)`，再换 PK 为 `case_id`；② 新增 4 个 `bigint` 列并回填（含自连接回填 `source_case_id`）；③ 同步给 `organizer` 加 `current_case_id` 回填并删 `current_case_ref`、加 `fk_organizer_current_case`；④ 待步骤 3、4 解绑子表对 `case_ref` 的外键后，删本表 4 条旧 ref 外键、`uq_org_cert_current_case(organizer_ref, current_process_marker)`、`idx_org_cert_case_org_time`，删 4 列，重建 `uq_org_cert_current_case(organizer_id, current_process_marker)`、`idx_org_cert_case_org_time(organizer_id, submitted_at DESC)` 与 4 条 `bigint` FK |
| **3** | `organizer_certification_material` (75) | `material_ref` | `material_id` | 保留 `material_ref` (`uq_org_cert_material_ref`) | **删 2 列**：`case_ref`→`case_id`、`submitted_by_account_ref`→`submitted_by_account_id` | 先删 `fk_org_cert_material_case` / `fk_org_cert_material_submitter`、`uq_org_cert_material_version(case_ref,...)`、`idx_org_cert_material_case`；换 PK 为 `material_id` + `UNIQUE(material_ref)`；新增并回填 `case_id`/`submitted_by_account_id` 后删旧 2 列；重建 `uq_org_cert_material_version(case_id, material_code, material_version)`、`idx_org_cert_material_case(case_id, material_code)` 与 2 条 `bigint` FK |
| **4** | `organizer_certification_history` (176-2=174) | `history_ref` | `history_id` | 保留 `history_ref` (`uq_org_cert_history_ref`) | **删 4 列**：`organizer_ref`→`organizer_id`、`case_ref`→`case_id NULL`、`actor_account_ref`→`actor_account_id`、`audit_ref`→`audit_log_id` | 删 4 条旧 ref 外键与 `idx_org_cert_history_org_time`；换 PK 为 `history_id` + `UNIQUE(history_ref)`；新增并回填 4 个 `bigint` 列后删旧 4 列；重建 `idx_org_cert_history_org_time(organizer_id, occurred_at DESC)` 与 4 条 `bigint` FK |
| **5** | `food_market_application_policy` (1552-6=1546) | `policy_ref` | `policy_id` | 保留 `policy_ref` (`uq_market_policy_ref`) | **删 2 列**：`market_ref`→`market_id`、`updated_by_account_ref`→`updated_by_account_id` | 删 `fk_market_policy_market` / `fk_market_policy_actor`、`uq_market_application_policy_market(market_ref)`；换 PK 为 `policy_id` + `UNIQUE(policy_ref)`；回填 2 个 `bigint` 列后删旧 2 列；重建 `uq_market_application_policy_market(market_id)` 与 2 条 `bigint` FK |
| **6** | `food_market_lifecycle_history` (896-18=878) | `history_ref` | `history_id` | 保留 `history_ref` (`uq_market_lifecycle_history_ref`) | **删 3 列**：`market_ref`→`market_id`、`actor_account_ref`→`actor_account_id`、`audit_ref`→`audit_log_id` | 删 3 条旧 ref 外键与 `idx_market_lifecycle_history_market_time`；换 PK 为 `history_id` + `UNIQUE(history_ref)`；回填 3 个 `bigint` 列后删旧 3 列；重建 `idx_market_lifecycle_history_market_time(market_id, occurred_at DESC)` 与 3 条 `bigint` FK |
| **7** | `food_market_publication_history` (28-1=27) | `history_ref` | `history_id` | 保留 `history_ref` (`uq_market_public_history_ref`) | **删 3 列**：`market_ref`→`market_id`、`actor_account_ref`→`actor_account_id`、`audit_ref`→`audit_log_id` | 删 3 条旧 ref 外键与 `idx_market_public_history_market_time`；换 PK 为 `history_id` + `UNIQUE(history_ref)`；回填 3 个 `bigint` 列后删旧 3 列；重建 `idx_market_public_history_market_time(market_id, occurred_at DESC)` 与 3 条 `bigint` FK |
| **8** | `onsite_deadline_policy` (75) | `market_ref` | `policy_id` | *(1:1 市集附属表，对外通过 `food_market.market_ref` 标识)* | **删 1 列**：`market_ref`→`market_id BIGINT NOT NULL UNIQUE` | 删 `fk_onsite_policy_market`；新增 `market_id` 回填并设 `NOT NULL`；`DROP PRIMARY KEY, ADD COLUMN policy_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY FIRST, DROP COLUMN market_ref, ADD UNIQUE uq_onsite_deadline_policy_market(market_id), ADD CONSTRAINT fk_onsite_policy_market FOREIGN KEY (market_id) REFERENCES food_market(market_id)` |
| **9** | `market_closeout` (69)<br>+ 联动 `market_end_check` (138) | `market_ref` | `closeout_id` | *(1:1 市集附属表；`market_end_check` 已有 `check_id` PK 与 `check_ref` UNIQUE)* | `market_closeout` **删 2 列**：`market_ref`→`market_id`、`latest_check_ref`→`latest_check_id`；`market_end_check` **删 1 列**：`market_ref`→`market_id` | ① 先给 `market_end_check` 加 `market_id` 回填并建 `UNIQUE uq_end_check_scope_id(check_id, market_id)`、`UNIQUE uq_end_check_version_id(market_id, version)`、`fk_end_check_market_id`；② 给 `market_closeout` 新增 `market_id`/`latest_check_id` 回填并设 `NOT NULL`，删旧复合外键 `fk_closeout_check` 与 `fk_closeout_market`，换 PK 为 `closeout_id` 并删 `market_ref`/`latest_check_ref`，重建 `UNIQUE uq_market_closeout_market(market_id)`、`fk_closeout_market(market_id)` 与复合外键 `fk_closeout_check(latest_check_id, market_id) REFERENCES market_end_check(check_id, market_id)`；③ 最后给 `market_end_check` 删 `fk_end_check_market`、`uq_end_check_scope`、`uq_end_check_version` 与 `market_ref` 列 |

#### 3.7.2 B-5 外部 `*_ref` 保留 vs 跨表冗余 `*_ref` 清理边界明示

- **严格保留的对外防枚举 `*_ref`（0 删除）**：各实体表自身的唯一外部标识（`food_market.market_ref`、`organizer.organizer_ref`、`user_account.account_ref`、`audit_log.audit_ref`、`file_metadata.object_ref`、`merchant_certification.certification_ref`、`organizer_certification_case.case_ref`、`organizer_certification_material.material_ref`、`organizer_certification_history.history_ref`、`food_market_application_policy.policy_ref`、`food_market_lifecycle_history.history_ref`、`food_market_publication_history.history_ref`、`participation_publication.publication_ref`、`participation_publication_history.history_ref`、`market_end_check.check_ref` 等全部保留 `UNIQUE NOT NULL`）。
- **彻底清零的跨表冗余 `*_ref` 拷贝（共清理 24 处，含 V25 1 处 + V28 23 处）**：
  - `market_ref` 出现表数：**7 表 → 1 表**（仅 `food_market`）；
  - `organizer_ref` 出现表数：**4 表 → 1 表**（仅 `organizer`）；
  - `audit_ref` 出现表数：**4 表 → 1 表**（仅 `audit_log`）；
  - `case_ref` 出现表数：**3 表 → 1 表**（仅 `organizer_certification_case`；另 `organizer.current_case_ref` 已转为 `current_case_id`）；
  - `publication_ref` 出现表数：**2 表 → 1 表**（仅 `participation_publication`）；
  - 另同步清理跨表 `*_account_ref`（6 处）、`source_case_ref`（1 处）、`latest_check_ref`（1 处）、`organizer_certification_material.object_ref`（1 处）。
- **暂不动边界说明（显式标注以防范围漂移）**：非 `varchar` 主键表中的 4 处切片 3/4 跨表外键引用列（`activity_review.assignment_ref`、`participation_decision.assignment_ref`、`vendor_special_confirmation.assignment_ref`、`onsite_allocation.decision_ref`）所在表主键均已是 `bigint AUTO_INCREMENT`，本次不顺带扩大改造面，保持最小闭环；所有业务查询通过 `JOIN` 主表还原对外 `*_ref`，对外 JSON 与接口签名 **100% 不变**。

---

## 四、每项受影响的代码面逐项核对清单

> **特别守门提醒（Contract Tests）**：[Slice1SchemaContractTest.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/domain/entity/Slice1SchemaContractTest.java) 与 [Slice2SchemaContractTest.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/domain/entity/Slice2SchemaContractTest.java) 仅断言历史 `V3`/`V4`/`V5` 脚本原文，**绝不可修改历史 `V1–V22` SQL**，因此这两项契约测试将保持 100% 绿灯；[Slice1MapperXmlContractTest.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/mapper/Slice1MapperXmlContractTest.java) 会解析全部 8 份 Slice 1 Mapper XML（含 `OrganizerCertificationCurrentMapper.xml`），若保留该 XML 并改写为查询 `organizer` 表则天然通过。

| 重构项 | Java Entity / Query / VO | Mapper 接口 & XML | Service 实现 | OpenAPI / 前端 | 单元测试与 `*IT` / live 测试 |
|---|---|---|---|---|---|
| **B-1** (`V23`) | `AiTaskInputEntity.java`（删 2 属性） | — | `MerchantCertificationServiceImpl.java`（L548-550 删 2 行赋值） | 0 处 | 核查 `Slice2MySqlIT` / `Slice2RuntimeMySqlIT` 是否有直插 2 列 |
| **B-4** (`V23`) | `Notification.java`（L49）、`NotificationRecord.java`（L18） | `NotificationMapper.xml`（仅删 L88/252/346 主表列；保留子表列） | 0 处（`NoticeServiceImpl` 不读写主表 `failureCode`） | **0 处**（已核实 `openapi/slice-0.yaml` 与 `NoticeView.vue` 仅用子表通道 `failureCode`） | `NoticeReachAndMailChannelTest.java` / `NoticeServiceTest.java` 回归验证 |
| **B-2 + B-6** (`V24`) | **删除** `MerchantRegistrationHistoryEntity.java`、`QualificationSubjectGateHistoryEntity.java` | **删除** `MerchantRegistrationHistoryMapper.java`、`QualificationSubjectGateHistoryMapper.java` | `MerchantCertificationServiceImpl.java`（移除 2 Mapper 注入；`appendGateHistory` 改调 `requiredAuditService.record`；确认注册路径全覆盖审计）、`MerchantRegistrationGovernanceServiceImpl.java`（移除 `historyMapper`） | 0 处 | `MerchantCertificationClosureTest.java`（更新构造器与 mock）、`Slice2MySqlIT.java`、`Slice2RuntimeMySqlIT.java`、`S3CompatibleObjectStoreIT.java` |
| **B-3** (`V25`) | `OrganizerCertificationMaterial.java`（加 `fileMetadataId`；保留 4 投影字段供读） | `FileMetadataMapper.java`（补 `selectByObjectRef`）、`OrganizerCertificationMaterialMapper.xml`（`insert` 写 `file_metadata_id`；`SELECT` 与 `countByOrganizerAndObjectRef` `LEFT/INNER JOIN file_metadata`） | `OrganizerCertificationServiceImpl.java`（`storeOrResolve` multipart 上传同步插入 `file_metadata(BOUND)` 并返回 `fileMetadataId`；`toMaterial` 仅赋 `fileMetadataId`） | 0 处 | `OrganizerCertificationMaterialPathTest.java`、`OrganizerCertificationCorrectionTest.java`、`OrganizerCertificationCaseIT.java`、`S3CompatibleObjectStoreIT.java` |
| **B-7A** (`V26`) | **新增统一实体** `MerchantCertificationEntity.java`、`MerchantCertificationStateTransitionEntity.java`（**删除**旧 4 个 Subject/Qualification 实体）；更新 `CertificationMaterialEntity.java`、`CertificationReviewEntity.java`、`AiProcessingTaskEntity.java`（双外键合为单一 `certificationId`） | **新增** `MerchantCertificationMapper.java`、`MerchantCertificationStateTransitionMapper.java`（**删除**旧 4 个 Mapper）；更新 `CertificationMaterialFileLinkMapper.java`、`MerchantCertificationQueryMapper.java`、`MerchantCertificationQueryMapper.xml`（全部 28 处双表查改单表加 `cert_kind_code` 条件）、`ActivityAdmissionMapper.xml`（L85-86 `subjectCursor`/`qualificationCursor` 改为 `JOIN merchant_certification c ON c.certification_id=t.certification_id AND c.cert_kind_code='SUBJECT'/'QUALIFICATION'`）、`MarketCloseoutMapper.xml`（L18/23 改单表加 `cert_kind_code`） | `MerchantCertificationServiceImpl.java`（统一读写新 2 Mapper + 材料/复核/AI任务改单一 `certificationId`，**严格保持主体/资质双轨方法、单向联动、审核分流与对外 VO 零变化**） | 0 处 | `MerchantCertificationClosureTest.java`、`Slice2MySqlIT.java`、`Slice2RuntimeMySqlIT.java`、`Slice3/4/5RuntimeMySqlIT.java`、`S3CompatibleObjectStoreIT.java`、`frontend/tests/live-admission.test.js`（L47-48,54）、`frontend/tests/live-onsite.test.js`（L51-52,58） |
| **B-7B** (`V27`) | `Organizer.java`（可补充 9 个 `cert*` 属性）；`OrganizerCertificationCurrent.java` 可留作投影 VO/DTO 以最小改动 Service | `OrganizerCertificationCurrentMapper.xml`（全部改查/改写 `organizer` 主表 `cert_*` 列，移除 `insert`）、`FoodMarketMapper.xml`（L85 移除 `JOIN organizer_certification_current`）、`MarketCloseoutMapper.xml`（L27 移除 `JOIN organizer_certification_current`） | `OrganizerCertificationServiceImpl.java`（移除 `current == null` 时 `currentMapper.insert` 分支，直接更新 `organizer`；其余状态机逻辑不变） | 0 处 | `OrganizerCertificationCorrectionTest.java`、`OrganizerCertificationMaterialPathTest.java`、`OrganizerCertificationCaseIT.java`、`Slice3/4/5RuntimeMySqlIT.java`、`frontend/tests/live-admission.test.js`（L32）、`frontend/tests/live-onsite.test.js`（L36） |
| **B-5** (`V28`) | `MarketApplicationPolicy.java`（加 `id`/`marketId`/`updatedByAccountId`）、`MarketLifecycleHistory.java`、`MarketPublicationHistory.java`、`OrganizerCertificationCase.java`、`OrganizerCertificationMaterial.java`、`OrganizerCertificationHistory.java`、`CloseoutRecords.java`、`OnsiteRecords.java`（均保留原对外 `*_ref` 读投影字段） | `MarketApplicationPolicyMapper.xml`、`MarketLifecycleHistoryMapper.xml`、`MarketPublicationHistoryMapper.xml`、`OrganizerCertificationCurrentMapper.xml`（`current_case_id` `LEFT JOIN organizer_certification_case` 还原 `current_case_ref`）、`OrganizerCertificationCaseMapper.xml`、`OrganizerCertificationMaterialMapper.xml`、`OrganizerCertificationHistoryMapper.xml`、`ActivityAdmissionMapper.xml`（L87 `organizerCursor` 直接取 `MAX(h.audit_log_id)` 无需再 `JOIN audit_log`！）、`MarketCloseoutMapper.xml`（`market_closeout`、`market_end_check`、`participation_publication`、`participation_publication_history`）、`OnsiteMapper.xml`（`onsite_deadline_policy` 改 `market_id`） | `MarketLifecycleServiceImpl.java`、`OrganizerCertificationServiceImpl.java`、`MarketCloseoutServiceImpl.java`、`OnsiteServiceImpl.java`（写入时传数字 ID，读取仍返回原 `*_ref` VO） | 0 处 | `MarketHistoryTest.java`、`MarketLifecycleEventKeyTest.java`、`MarketRecruitmentServiceTest.java`、`OnsiteMobileWorkflowTest.java`、`PublicationConsentAndBatchTest.java`、`AdmissionConsentFormRevocationTest.java`、`OrganizerCertificationCorrectionTest.java`、`OrganizerCertificationMaterialPathTest.java`、`OrganizerCertificationCaseIT.java`、`Slice3/4/5RuntimeMySqlIT.java`、`frontend/tests/live-admission.test.js`（L39）、`frontend/tests/live-onsite.test.js`（L43） |

---

## 五、分期数据迁移映射与前后对账 SQL 规范（可执行门禁）

> **强制止损规则**：第 2 步每执行完一个版本（`V23`→`V28`），必须立即运行对应“迁移前基线”与“迁移后对账”SQL 并留存结果。**凡任何一项门禁指标不满足，立即停止推进后续版本，查明原因后再继续。**

### 5.1 `V23`（B-1 + B-4）对账 SQL
- **迁移前门禁**：
  ```sql
  SELECT COUNT(*) AS ati_rows FROM ai_task_input;
  SELECT COUNT(*) AS notif_rows, SUM(failure_code IS NOT NULL) AS nn_fail, SUM(delivery_state_code <> 'AVAILABLE') AS non_avail FROM notification;
  -- 门禁：nn_fail = 0 且 non_avail = 0
  ```
- **迁移后对账**：
  ```sql
  SELECT COUNT(*) AS ati_rows FROM ai_task_input; -- 严格等于 84
  SELECT COUNT(*) AS notif_rows FROM notification; -- 严格等于 2327
  SELECT COUNT(*) AS leftover_cols FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND ((TABLE_NAME = 'ai_task_input' AND COLUMN_NAME IN ('input_summary', 'input_sha256'))
      OR (TABLE_NAME = 'notification' AND COLUMN_NAME = 'failure_code')); -- 必须 = 0
  ```

### 5.2 `V24`（B-2 + B-6）对账 SQL
- **迁移前基线**：
  ```sql
  SELECT COUNT(*) AS audit_before FROM audit_log;
  SELECT COUNT(*) AS mrh_cnt, BIT_XOR(CRC32(CONCAT_WS('|', history_id, merchant_id, to_status_code, event_reason_code, COALESCE(request_fingerprint,'')))) AS mrh_crc FROM merchant_registration_history;
  SELECT COUNT(*) AS qgh_cnt, BIT_XOR(CRC32(CONCAT_WS('|', history_id, qualification_certification_id, subject_certification_id, gate_before_code, gate_after_code, trigger_code))) AS qgh_crc FROM merchant_qualification_subject_gate_history;
  ```
- **迁移后对账**：
  ```sql
  SELECT COUNT(*) AS migrated_mrh FROM audit_log WHERE event_key LIKE 'evt_t151_mrh_%'; -- 必须 = mrh_cnt (47)
  SELECT COUNT(*) AS migrated_mrh_h6_fp FROM audit_log WHERE event_key = 'evt_t151_mrh_6' AND request_fingerprint IS NOT NULL; -- 必须 = 1（验证 history_id=6 指纹留痕！）
  SELECT COUNT(*) AS migrated_qgh FROM audit_log WHERE event_key LIKE 'evt_t151_qgh_%'; -- 必须 = qgh_cnt (15)
  SELECT COUNT(*) AS dropped_tbls FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('merchant_registration_history', 'merchant_qualification_subject_gate_history'); -- 必须 = 0
  ```

### 5.3 `V25`（B-3）对账 SQL
- **迁移前门禁**：
  ```sql
  SELECT COUNT(*) AS ocm_cnt, COUNT(DISTINCT object_ref) AS dist_ref,
         SUM(object_ref IS NOT NULL AND object_ref NOT REGEXP '^obj_[0-9a-f]{32}$') AS bad_fmt,
         BIT_XOR(CRC32(CONCAT_WS('|', material_ref, object_ref, LOWER(object_sha256), object_mime, object_size_bytes))) AS ocm_obj_crc
  FROM organizer_certification_material;
  -- 门禁：bad_fmt = 0
  ```
- **迁移后对账**：
  ```sql
  SELECT COUNT(*) AS ocm_cnt,
         SUM(m.file_metadata_id IS NULL) AS null_fm_id,
         BIT_XOR(CRC32(CONCAT_WS('|', m.material_ref, fm.object_ref, fm.object_sha256, fm.object_mime, fm.object_size_bytes))) AS joined_obj_crc
  FROM organizer_certification_material m
  LEFT JOIN file_metadata fm ON fm.file_metadata_id = m.file_metadata_id;
  -- 门禁：ocm_cnt = 75，null_fm_id = 0，joined_obj_crc 与迁移前 ocm_obj_crc 逐位一致！
  SELECT COUNT(*) AS removed_cols FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'organizer_certification_material'
    AND COLUMN_NAME IN ('object_ref', 'object_sha256', 'object_mime', 'object_size_bytes'); -- 必须 = 0
  ```

### 5.4 `V26`（B-7A：商户认证域合并）对账 SQL
- **迁移前基线**：
  ```sql
  SELECT COUNT(*) AS subj_cnt, BIT_XOR(CRC32(CONCAT_WS('|', subject_cert_ref, merchant_id, certification_version, current_marker, current_effect_status_code, process_status_code))) AS subj_crc FROM merchant_subject_certification;
  SELECT COUNT(*) AS qual_cnt, BIT_XOR(CRC32(CONCAT_WS('|', qualification_cert_ref, merchant_id, certification_version, current_marker, current_effect_status_code, subject_applicability_gate_code))) AS qual_crc FROM merchant_qualification_certification;
  SELECT COUNT(*) AS st_cnt FROM merchant_subject_certification_state_transition;
  SELECT COUNT(*) AS qt_cnt FROM merchant_qualification_certification_state_transition;
  -- 准入游标对账基线（记录原 666 条报名的失效判定真值摘要！）
  SELECT COUNT(*) AS app_cnt,
         SUM((SELECT COALESCE(MAX(t.transition_id), 0) FROM merchant_subject_certification_state_transition t JOIN merchant_subject_certification c ON c.subject_certification_id=t.subject_certification_id WHERE c.merchant_id=a.merchant_id AND t.state_dimension_code='EFFECTIVENESS' AND t.to_state_code<>'APPROVED_VALID') > a.subject_cursor) AS subj_lost_cnt,
         SUM((SELECT COALESCE(MAX(t.transition_id), 0) FROM merchant_qualification_certification_state_transition t JOIN merchant_qualification_certification c ON c.qualification_certification_id=t.qualification_certification_id WHERE c.merchant_id=a.merchant_id AND t.state_dimension_code='EFFECTIVENESS' AND t.to_state_code<>'APPROVED_VALID') > a.qualification_cursor) AS qual_lost_cnt
  FROM activity_application a;
  -- 下游 3 表关联 ref 校验和
  SELECT COUNT(*) AS mat_cnt, BIT_XOR(CRC32(CONCAT_WS('|', m.material_ref, COALESCE(s.subject_cert_ref, q.qualification_cert_ref)))) AS mat_crc
  FROM merchant_certification_material m
  LEFT JOIN merchant_subject_certification s ON s.subject_certification_id = m.subject_certification_id
  LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id = m.qualification_certification_id;
  SELECT COUNT(*) AS rev_cnt, BIT_XOR(CRC32(CONCAT_WS('|', r.review_ref, COALESCE(s.subject_cert_ref, q.qualification_cert_ref)))) AS rev_crc
  FROM merchant_certification_review r
  LEFT JOIN merchant_subject_certification s ON s.subject_certification_id = r.subject_certification_id
  LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id = r.qualification_certification_id;
  SELECT COUNT(*) AS task_cnt, BIT_XOR(CRC32(CONCAT_WS('|', t.task_ref, COALESCE(s.subject_cert_ref, q.qualification_cert_ref)))) AS task_crc
  FROM ai_processing_task t
  LEFT JOIN merchant_subject_certification s ON s.subject_certification_id = t.subject_certification_id
  LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id = t.qualification_certification_id;
  ```
- **迁移后对账**：
  ```sql
  SELECT cert_kind_code, COUNT(*) AS cnt,
         BIT_XOR(CRC32(CONCAT_WS('|', certification_ref, merchant_id, certification_version, current_marker, current_effect_status_code,
           CASE WHEN cert_kind_code='SUBJECT' THEN process_status_code ELSE subject_applicability_gate_code END))) AS crc
  FROM merchant_certification GROUP BY cert_kind_code;
  -- 门禁：SUBJECT 595 行 crc = subj_crc；QUALIFICATION 584 行 crc = qual_crc
  SELECT c.cert_kind_code, COUNT(*) AS trans_cnt
  FROM merchant_certification_state_transition t JOIN merchant_certification c ON c.certification_id = t.certification_id
  GROUP BY c.cert_kind_code; -- 门禁：SUBJECT=251，QUALIFICATION=218
  -- 准入游标真值迁移前后必须 100% 恒等！
  SELECT COUNT(*) AS app_cnt,
         SUM((SELECT COALESCE(MAX(t.transition_id), 0) FROM merchant_certification_state_transition t JOIN merchant_certification c ON c.certification_id=t.certification_id WHERE c.merchant_id=a.merchant_id AND c.cert_kind_code='SUBJECT' AND t.state_dimension_code='EFFECTIVENESS' AND t.to_state_code<>'APPROVED_VALID') > a.subject_cursor) AS subj_lost_cnt,
         SUM((SELECT COALESCE(MAX(t.transition_id), 0) FROM merchant_certification_state_transition t JOIN merchant_certification c ON c.certification_id=t.certification_id WHERE c.merchant_id=a.merchant_id AND c.cert_kind_code='QUALIFICATION' AND t.state_dimension_code='EFFECTIVENESS' AND t.to_state_code<>'APPROVED_VALID') > a.qualification_cursor) AS qual_lost_cnt
  FROM activity_application a;
  -- 下游 3 表校验和必须与迁移前 mat_crc / rev_crc / task_crc 逐位一致！
  SELECT COUNT(*) AS mat_cnt, BIT_XOR(CRC32(CONCAT_WS('|', m.material_ref, c.certification_ref))) AS mat_crc
  FROM merchant_certification_material m JOIN merchant_certification c ON c.certification_id = m.certification_id;
  SELECT COUNT(*) AS rev_cnt, BIT_XOR(CRC32(CONCAT_WS('|', r.review_ref, c.certification_ref))) AS rev_crc
  FROM merchant_certification_review r JOIN merchant_certification c ON c.certification_id = r.certification_id;
  SELECT COUNT(*) AS task_cnt, BIT_XOR(CRC32(CONCAT_WS('|', t.task_ref, c.certification_ref))) AS task_crc
  FROM ai_processing_task t JOIN merchant_certification c ON c.certification_id = t.certification_id;
  ```

### 5.5 `V27`（B-7B：主办方当前认证合入 `organizer`）对账 SQL
- **迁移前基线**：
  ```sql
  SELECT COUNT(*) AS org_cnt FROM organizer; -- 1081
  SELECT COUNT(*) AS matched_occ,
         BIT_XOR(CRC32(CONCAT_WS('|', o.organizer_ref, occ.current_effect_status, COALESCE(occ.current_certification_ref,''), COALESCE(occ.current_case_ref,''), occ.version))) AS matched_crc
  FROM organizer o INNER JOIN organizer_certification_current occ ON occ.organizer_ref = o.organizer_ref; -- 1057
  SELECT COUNT(*) AS orphan_occ FROM organizer_certification_current occ
  WHERE NOT EXISTS (SELECT 1 FROM organizer o WHERE o.organizer_ref = occ.organizer_ref); -- 6
  ```
- **迁移后对账**：
  ```sql
  SELECT COUNT(*) AS org_cnt,
         SUM(cert_updated_at IS NOT NULL) AS backfilled_cnt,
         SUM(cert_updated_at IS NULL AND cert_effect_status = 'NOT_SUBMITTED' AND cert_version = 0) AS default_cnt,
         BIT_XOR(CRC32(CONCAT_WS('|', organizer_ref, cert_effect_status, COALESCE(current_certification_ref,''), COALESCE(current_case_ref,''), cert_version))) AS after_matched_crc
  FROM organizer WHERE cert_updated_at IS NOT NULL; -- matched_crc 严格一致
  SELECT COUNT(*) AS archived_orphan_occ FROM audit_log WHERE event_key LIKE 'evt_t151_orphan_occ_%'; -- 必须 = 6
  ```

### 5.6 `V28`（B-5：9 张 `varchar(64)` 主键表改 `bigint AUTO_INCREMENT` + 23 处跨表 `*_ref` 清理）对账 SQL
- **迁移前基线**：对全部 12 张受影响表（9 张改主键表 + `participation_publication_history`、`market_end_check`、`organizer`）分别计算“有效关联行计数 + `BIT_XOR(CRC32(...))`”（拼接自身 ref + 父 ref + 核心状态/版本列）。
- **迁移后总门禁**：
  ```sql
  -- 1) 验证全库 varchar(64) 主键表清零（仅 flyway_schema_history 的 installed_rank 为 int，其余业务表全部 bigint AUTO_INCREMENT）
  SELECT k.TABLE_NAME, c.COLUMN_NAME, c.DATA_TYPE, c.EXTRA
  FROM information_schema.KEY_COLUMN_USAGE k
  INNER JOIN information_schema.COLUMNS c
    ON c.TABLE_SCHEMA = k.TABLE_SCHEMA AND c.TABLE_NAME = k.TABLE_NAME AND c.COLUMN_NAME = k.COLUMN_NAME
  WHERE k.TABLE_SCHEMA = DATABASE() AND k.CONSTRAINT_NAME = 'PRIMARY' AND c.DATA_TYPE = 'varchar';
  -- 门禁：必须返回 0 行！

  -- 2) 验证跨表冗余 *_ref 清零（market_ref/organizer_ref/audit_ref/case_ref/publication_ref 各仅存在于唯一主表）
  SELECT COLUMN_NAME, COUNT(*) AS tbl_cnt, GROUP_CONCAT(TABLE_NAME ORDER BY TABLE_NAME) AS tbls
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND COLUMN_NAME IN ('market_ref', 'organizer_ref', 'audit_ref', 'case_ref', 'publication_ref')
  GROUP BY COLUMN_NAME;
  -- 门禁：每列 tbl_cnt 均必须 = 1！

  -- 3) 验证全部 39 条无父孤儿归档 + 18 条 audit_log 存根补齐
  SELECT action_code, COUNT(*) AS cnt FROM audit_log
  WHERE event_key LIKE 'evt_t151_%'
  GROUP BY action_code;
  -- 门禁：HISTORICAL_ORPHAN_ARCHIVED = 45 (V27 6 + V28 39)，HISTORICAL_AUDIT_STUB_RESTORED = 18

  -- 4) 验证每张改造表通过 JOIN 主表还原的 CRC32 校验和与迁移前 100% 逐位一致，且全库表数 = 53、总列数 = 652。
  ```

---

## 六、预计缩减表数与列数精算汇总

| 阶段 | 表数（含 `flyway_schema_history`） | 总列数 | 关键结构“去 AI 味”量化指标 |
|---|---:|---:|---|
| V18 原始基线（T147） | 58 | 715 | `slice1_*` 16 列；僵尸列 5 列；派生哈希 1 列；`varchar(64)` 主键 10 表；只写不读历史 2 表；双轨 XOR 反模式 3 表 |
| V22 当前基线（T148/T150 后） | 58 | 704 | A-1..A-4 已完成（`-11` 列、重命名 11 列） |
| **V23（B-1 + B-4）** | 58 | 701 (`-3`) | 删 `ai_task_input` 2 列 + `notification.failure_code` 1 列 |
| **V24（B-2 + B-6）** | 56 (`-2`) | 678 (`-23`) | 下线 2 张只写不读历史表，62 行全量无损迁入 `audit_log` |
| **V25（B-3）** | 56 (`0`) | 675 (`-3`) | 组织材料 75 对象统一收口至 `file_metadata` 外键，删 4 元重复对象列 |
| **V26（B-7A）** | 54 (`-2`) | 644 (`-31`) | 商户认证 4 表→2 表；3 张下游表消除双外键 XOR 反模式；94 条准入游标保真平移 |
| **V27（B-7B）** | 53 (`-1`) | 643 (`-1`) | `organizer_certification_current` 合入 `organizer` 主表 |
| **V28（B-5）** | **53 (`0`)** | **652 (`+9`)** | 剩余 9 张 `varchar(64)` 主键表全改 `bigint AUTO_INCREMENT`（10→**0 表**）；清理 23 处跨表冗余 `*_ref` 外键；63 处历史断链清零 |
| **本轮 B 级总净变化（V22 → V28）** | **`-5` 张表**（58→53） | **净 `-52` 列**（704→652） | 累计从 V18 基线算共 **-5 表、-63 列**；`varchar(64)` 聚簇主键 **0 张**；XOR 双外键 **0 张**；只写不读历史表 **0 张**；对外契约破坏 **0 处** |

---

## 七、回滚口径与风险控制（无副本备份前提）

严格遵循本项目“**不新建副本备份、不建新分支、不建隔离测试库**”约束，本轮 B 级大重构采用 **“前向分期门禁 + Git 代码历史 + 迁移前对账基线”** 三层止损与回滚口径：

1. **分期门禁止损（第一道防线）**：`V23`–`V28` 严格拆分为 6 个独立前向 Flyway 脚本；每个版本执行前先跑前置门禁 SQL（核实 0 意外非空/断链/格式违例），单条迁移内对 MySQL DDL 之外的 DML 先执行再核对行数；任一版本遇异常立即停在当前版本，绝不继续执行下一版本。
2. **代码与结构回滚口径**：
   - **代码层**：依托现有 Git 提交历史与工作区 diff 精确回退受影响的 Entity/Mapper/XML/Service/Test。
   - **数据库层**：MySQL 8.4 DDL 会隐式提交，且 Flyway 不自动回滚；因此若某一版本发生未预料逻辑偏差，**优先以新增前向修正脚本（`V29__...`）依据迁移前留存的对账基线与 `audit_log` 归档记录无损修补**（例如 `V24` 迁入的 62 行、`V27`/`V28` 归档的 45 行孤儿均完整带原始 ID/状态落于 `audit_log`，`V26` 新表与 `V28` 新表均 100% 保留原始 `*_ref` 与全部业务列，具备完整前向可逆重构信息）；仅在开发库发生不可调和结构损坏且获用户明确授权时，方按常规开发库重建流程由 Flyway 从头初始化。
3. **清表风险测试红线（给第 2 步与第 3 步）**：
   - 运行回归测试时，**严禁直接对开发库运行会 `DELETE`/`TRUNCATE` 表的 `*IT` 集成测试**（如 `Slice0FullStackMySqlIT`、`Slice2RuntimeMySqlIT`、`Slice3/4/5RuntimeMySqlIT`、`OrganizerCertificationCaseIT` 等），只允许运行无状态单元测试（`mvn test`）+ 真实运行服务的非破坏性 HTTP 验收与只读 SQL 核验。
   - 测试源码中涉及旧表名/旧列名的 `*IT` 文件须按第四节清单**同步修改使其编译通过**（确保 `mvn test-compile` 通过），但不在开发库执行清表 `*IT`。

---

## 八、与 `docs/01-产品需求与业务规则.md` 的物理模型差异单列说明

> 严格不修改 `docs/01-产品需求与业务规则.md` 原文；以下 3 处物理落表形态变化已获用户 2026-12-08 14:04 立项批准，现单列备查并同步登记于 `remediation-log.md`：

1. **商户主体认证与经营资质认证（B-7A）**：`docs/01` 在业务规则层要求主体认证与经营资质认证具备双轨独立效力、独立审核进度与主体失效对资质的单向联动。本次立项决定在物理层将原 4 张镜像表合并为 `merchant_certification` + `merchant_certification_state_transition` 2 张表，通过 `cert_kind_code`、双轨独立唯一键 `uq_merchant_cert_current(merchant_id, cert_kind_code, current_slot)`、双轨独立版本键与 CHECK `ck_merchant_cert_subject_gate_scope` 在数据库层 **100% 等价维持全部双轨独立与单向联动业务规则**。
2. **主办方当前认证效力投影（B-7B）**：`docs/01` 要求主办方组织认证与商户认证完全分离且保有独立效力与案件过程。本次立项决定将原 1:1 投影表 `organizer_certification_current` 合并至 `organizer` 主表（以独立 `cert_version` / `cert_*` 承载当前认证效力投影），保留 `organizer_certification_case` / `material` / `history` 独立承载案件、材料与效力变迁历史，不与商户认证合并，业务逻辑 100% 等价。
3. **只写不读历史表收口至统一审计日志（B-2 / B-6）**：`docs/01` 要求商户注册过程与资质主体门禁联动具备不可覆写历史追溯。本次立项决定下线 `merchant_registration_history` 与 `merchant_qualification_subject_gate_history` 2 张只写不读独立表，将其 62 条历史记录（含 `history_id=6` 指纹）全量迁入 `audit_log` 并将后续运行期写入统一收口至 `requiredAuditService`，追溯链条零丢失且审计入口更统一。

---

## 九、附录：3 个 live 测试旧登录名/口令同步位点清单（供第 2 步一并处理）

> 按 T150 独立审查留档（`remediation-log.md:3362`）与本步源码实测核对，以下 3 份前端联调测试套件仍硬编码查询已于 T150 更名的旧登录名 `slice0-gate-*` 与旧测试口令，且其中 2 份还包含直接操作 B-5 / B-7 改造表的种子 SQL。第 2 步 GPT 在更新其 SQL 表结构时，可按需一并同步锚点登录名与凭据配置（**严禁在代码、日志或输出中硬编码或暴露敏感口令，建议使用环境变量或项目既有本地测试约定变量，且不恢复任何历史撤权角色**）：

| 文件路径 | 精确行号 | 现状问题（已核实） | 建议同步方向（给第 2 步） |
|---|---|---|---|
| [frontend/tests/live-admission.test.js](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/frontend/tests/live-admission.test.js) | `L26`（登录锚点）<br>`L32, L39, L47-48, L54`（种子 SQL）<br>登录凭据行（`L78` 附近） | ① `L26` 查 `WHERE login_identifier='slice0-gate-adminA'` 复制口令哈希（实库已于 T150 更名为 `organizer-it-0001`，旧名 0 行）；<br>② 登录调用仍传旧固定测试口令；<br>③ `L32` 插 `organizer_certification_current`、`L39` 用旧 `food_market_application_policy(market_ref, updated_by_account_ref)`、`L47-48, L54` 读写旧商户双认证表与 `qualification_certification_id`。 | ① 将复制口令哈希的锚点改为现行受保护验收账号（如 `organizer`）或通过环境变量注入；<br>② 同步登录测试口令为环境变量/当前有效测试口令；<br>③ 同步更新 `L32/39/47-48/54` SQL 适配 V26–V28 新表结构。 |
| [frontend/tests/live-onsite.test.js](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/frontend/tests/live-onsite.test.js) | `L30`（登录锚点）<br>`L36, L43, L51-52, L58`（种子 SQL）<br>`L82`（登录凭据） | ① `L30` 同样硬编码查询 `login_identifier='slice0-gate-adminA'`（0 行）；<br>② `L82` 传旧固定测试口令；<br>③ `L36/43/51-52/58` 种子 SQL 引用旧 `organizer_certification_current`、`food_market_application_policy` 及旧商户双认证表。 | 同上：同步锚点登录名（如 `organizer`）、同步测试口令读取方式，并更新 `L36/43/51-52/58` SQL 适配 V26–V28。 |
| [frontend/tests/live-closeout.test.js](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/frontend/tests/live-closeout.test.js) | `L29`（启动前置断言）<br>`L30`（固定平台/审核员登录名）<br>`L37`（锚点复制哈希）<br>`L46`（登录凭据） | ① `L29` 启动即断言 `login_identifier='slice0-gate-adminA'` 存在 1 行（实库为 0 行直接失败）；<br>② `L30` 硬编码 `platform: 'slice0-gate-platform'`（已更名为 `admin-it-0001`）与 `certReviewer: 'slice0-gate-certReviewer'`（已更名且**已撤权，不可恢复**，全库唯一有效审核员为受保护账号 `reviewer`！）；<br>③ `L37` 复制旧锚点哈希；`L46` 传旧固定测试口令。 | ① `L29` / `L37` 改为检查并引用现行有效账号锚点（`organizer` 或 `admin`）；<br>② `L30` 改为使用现行有效验收账号 `admin` 与 `reviewer`（**绝不恢复历史撤权账号角色**）；<br>③ `L46` 同步为当前测试凭据配置（从环境变量读取，不硬编码泄露）。 |
