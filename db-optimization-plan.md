# 美食市集平台（food-market-platform）数据库结构去 AI 味与分级优化方案（T148 第 1 步）

- **任务编号**：T148（第 1 步：方案设计）
- **编制方与模型**：Gemini（实际执行模型：Gemini 4 Neon；实际生效推理档位：xhigh）
- **编制日期**：2026-12-08
- **现状基线**：依据 `database-schema.md`（T147 实测导出：MySQL `8.4.11`，Flyway **V18**，**58 张基础表**含 `flyway_schema_history`、**715 个字段**、284 个索引、139 个外键、198 个 CHECK 约束、0 个视图），结合全仓前后端源码（`backend/src/main`、`backend/src/test`、`frontend/src`、`frontend/tests`）逐列静态读写扫描及开发库**只读事务**核验。
- **分级定义**：
  - **A 级（可安全执行，交第 2 步 GPT 实施）**：无代码引用或代码引用可同步改净、**零数据丢失**（列全为 NULL，或与正式权威列/同表列 100% 语义等价可无损归并/重算）、**对外 HTTP 接口与 OpenAPI 契约完全不变**、不触碰 `docs/01` 冻结规则。
  - **B 级（需用户定夺，第 2 步一项不碰）**：涉及历史非空数据丢弃、对外接口或 OpenAPI 契约变动、跨切片物理表重组/改聚簇主键、业务语义或 `docs/01` 规则判断。

---

## 一、初查线索独立核实总览（纠正观感误差）

对全部 6 类初查线索及全库 715 列做代码引用 + 实库只读复核，精确事实如下：

| 线索类别 | 初查线索描述 | 实测精确核实结果 | 分级去向 |
|---|---|---|---|
| **1. `food_market` 的 `slice1_*` 字段** | 16 个与正式字段平行的 `slice1_*` 列 | **拆分为两类**：仅 **5 列**与 V2 正式列 100% 平行重复（实库 1,548/1,546 非空行零差异，其中 3 列全仓 0 读取）；**其余 11 列**在 V2 中**无平行正式列**，承载唯一业务事实（1,546 行非空，被 5 个核心 Service 读写），**绝不可删**，应去前缀重命名。 | **5 列 A 级删除（V19）**<br>**11 列 A 级去前缀重命名（V20）** |
| **2. 哈希类字段** | 列出 12 处可疑哈希（排除 `password_hash`、`token_hash`、`invite_code_hash`） | 全库实测共 **14 个**哈希/指纹列（`object_sha256` 实为 **2 处**非 3 处）：**3 个**正当安全用途保留；**7 个**为业务强读写核心（含 `activity_application` 3 个 `*_basis_hash`、`merchant.registration_identity_fingerprint`、`audit_log` 2 个幂等列、`file_metadata.object_sha256`），**绝非无用 AI 味，必须保留**；**1 个**（`field_value_sha256`）全仓 0 读且 194/194 等于同行明文 SHA-256；**3 个**有非空历史值或历史路径耦合。 | **1 列 A 级删除（V22）**<br>**10 列保留**<br>**3 列 B 级待定夺** |
| **3. `varchar(36/64)` 与双 ID / `*_ref` 复制** | 129 列、26 表双 ID、`market_ref` 24 次 | 精确核实：`varchar(36/64)` 列共 **116 列**（`*_ref` 共 113 列）；同时有 `bigint` 自增主键 + 唯一 `*_ref` 的表 **33 张**；另有 **10 张表**直接以 `varchar(64) *_ref` 做 InnoDB 聚簇主键；`market_ref` 作为字段名出现 **7 张表**（含索引/约束文本在 schema 文档共出现 31 次）。对外用 `*_ref` 属正当防枚举设计，真实痛点是 10 张表聚簇主键为随机字符串及跨表冗余复制。 | **整体 B 级（长期结构治理）** |
| **4. 专属历史/变迁表与 `audit_log` 并存** | 9 张 history/state_transition 表 | 精确核实：共 **10 张**相关表（`audit_log` 1 张 + 专属历史/状态变迁表 **9 张**）。其中 **7 张**被业务查询或游标计算积极读取；仅 **2 张**（`merchant_qualification_subject_gate_history`、`merchant_registration_history`）全仓只写不读。 | **整体 B 级待定夺** |
| **5. JSON 快照类字段** | 11 个 JSON 快照列 | 精确核实：全库精确 **11 个 `json` 列**，**11/11 全部被前后端核心业务积极读写**（OCR 预填对照、准入/结案/公开不可变快照、招商配额、报名条件、现场事实等），**无一僵尸列**。 | **11 列均保留（规范化拆表属 B 级且不推荐）** |
| **6. 多套认证表** | 商户双认证与主办方认证多套表 | 精确核实：全库认证相关表共 **12 张**（商户认证域 7 张、主办方认证域 4 张、活动准入核验 1 张）。商户主体/资质双主表与双变迁表存在镜像重复，主办方 `current`/`case` 存在拆分冗余，但直接耦合 `docs/01` 双轨模型与 5 个切片 SQL。 | **整体 B 级待定夺** |
| **7. 全库补充深挖：真零写入僵尸列** | 初查未单列，全库 715 列扫描新检出 | 实库查出 **5 个 100% NULL 且全仓 0 写入的真僵尸列**（`rectification_closed_at`、`ai_original_value_summary`、`uncertainty_summary`/`conflict_summary`/`risk_summary`）以及 **1 个 0 写入但绑 OpenAPI/CHECK 的列**（`notification.failure_code`）。 | **5 列 A 级删除（V21）**<br>**1 列 B 级待定夺** |

---

## 二、逐项详细核查清单（代码引用证据 + 实库事实 + A/B 分级）

### 模块 A：A 级可安全执行项（交第 2 步 GPT 执行）

#### A-1：`food_market` 删除 5 个与 V2 正式列平行的冗余 `slice1_*` 字段（净减 5 列）

| 列名 | 对应正式列 | 代码引用证据（精确核实） | 实库只读现状（1,548 行） | 建议与理由 | 级别 |
|---|---|---|---|---|---|
| `slice1_display_name` | `display_name` (`NOT NULL`) | 写：`MarketLifecycleServiceImpl:203,280`、`FoodMarketMapper.xml:152,169`；读：`MarketLifecycleServiceImpl:594,727`、`MarketRecruitmentServiceImpl:146`、`OnsiteServiceImpl:686-687`、`OnsiteMapper.xml:15,108`；前端/OpenAPI：**0 处**。 | `diff = 0`，`null = 0`（1,548/1,548 与 `display_name` 100% 一致） | **删除**，全代码统一切换读写 `display_name`；同步更新 `MarketDisplayNameSyncTest` 断言为单列无双写。 | **A** |
| `slice1_market_version` | `version` (`NOT NULL`, default 0) | 写：`MarketLifecycleServiceImpl:213,328,367,422`、`FoodMarketMapper.xml:156,181`；读：`MarketLifecycleServiceImpl:264,327,359,366,379,599`、`FoodMarketMapper.xml:196`；前端/OpenAPI：**0 处**。 | 1,546/1,546 非空行与 `version` 0 差异；仅早期 V2 行 `market_id=1,2` 为 `NULL`（其 `version=0`） | **删除**，乐观锁与版本号全部统一读写正式列 `version`（VO 字段 `marketVersion` 与请求 `expectedVersion` 映射不变）。 | **A** |
| `slice1_created_by_account_ref` | `created_by_account_id`（FK `user_account.account_id`） | 写：`MarketLifecycleServiceImpl:214`、`FoodMarketMapper.xml:157`；**全仓读 = 0 处**；存在冗余外键 `fk_food_market_slice1_creator` 与同名索引；前端/OpenAPI：**0 处**。 | 1,546/1,546 非空行与 `JOIN user_account` 得到的 `ua.account_ref` 0 差异；`market_id=1,2` 为 `NULL`（其 `created_by_account_id` 为 3、5） | **删除**（先删外键与索引 `fk_food_market_slice1_creator`），创建人事实完全由 `created_by_account_id` 唯一表达。 | **A** |
| `slice1_created_at` | `created_at` (`NOT NULL`) | 写：`MarketLifecycleServiceImpl:215`、`FoodMarketMapper.xml:157`；**全仓读 = 0 处**；前端/OpenAPI：**0 处**。 | 1,546/1,546 非空行与 `created_at` 0 差异；`market_id=1,2` 为 `NULL` | **删除**，时间事实统一由 `created_at` 承载。 | **A** |
| `slice1_updated_at` | `updated_at` (`NOT NULL`) | 写：`MarketLifecycleServiceImpl:216,329,368,423`、`FoodMarketMapper.xml:157,182,194`；**全仓读 = 0 处**；前端/OpenAPI：**0 处**。 | 1,546/1,546 非空行与 `updated_at` 0 差异；`market_id=1,2` 为 `NULL` | **删除**，`updateSlice1` 仅更新 `updated_at = #{market.updatedAt}`。 | **A** |

> **关键约束依赖提醒（给第 2 步）**：`food_market` 的 CHECK 约束 `chk_food_market_slice1_row_presence` 引用了上述 5 列，删除前必须先 `DROP CHECK chk_food_market_slice1_row_presence`，并仅对剩余非空业务列重建 CHECK；历史种子/测试文件 `Slice3RuntimeMySqlIT:426`、`Slice4RuntimeMySqlIT:422`、`Slice5RuntimeMySqlIT:311`、`frontend/tests/live-admission.test.js:38`、`frontend/tests/live-onsite.test.js:42` 中硬编码的 `INSERT INTO food_market` 须同步移除这 5 列。

#### A-2：`food_market` 其余 11 个 `slice1_*` 唯一业务列去前缀重命名（列数不变，清零 `slice1_` 临时命名）

| 原列名 | 目标正式列名 | 代码引用范围（精确核实） | 实库非空行数 | 建议与理由 | 级别 |
|---|---|---|---|---|---|
| `slice1_category_code` | `category_code` | `FoodMarket.java:40`、`FoodMarketMapper.xml`、`MarketLifecycleServiceImpl`、`MarketRecruitmentServiceImpl`；前端/OpenAPI 0 处 | 1,546 / 1,548 | **重命名去前缀（绝不删除）**，承载唯一业务事实，无 V2 平行列 | **A** |
| `slice1_region_code` | `region_code` | 同上 + `FoodMarketMapper.xml:97`（索引 `idx_food_market_recruiting`） | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_venue_summary` | `venue_summary` | 同上 + `ActivityAdmissionServiceImpl:741`、`OnsiteMapper.xml:16,109` | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_planned_start_at` | `planned_start_at` | 同上 + `OnsiteMapper.xml:18,110` + CHECK `chk_food_market_slice1_time_order` | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_planned_end_at` | `planned_end_at` | 同上 + `ActivityAdmissionServiceImpl:794`、`OnsiteMapper.xml:19,111` | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_fact_started_at` | `fact_started_at` | `FoodMarket.java:55`、`FoodMarketMapper.xml`、`MarketLifecycleServiceImpl:502` + CHECK `chk_food_market_slice1_fact_order` | 216 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_fact_ended_at` | `fact_ended_at` | `FoodMarket.java:58`、`FoodMarketMapper.xml`、`MarketLifecycleServiceImpl:509` + CHECK `chk_food_market_slice1_fact_order` | 96 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_lifecycle_status` | `lifecycle_status` | `FoodMarket.java:61`、3 份 Mapper XML（`FoodMarket`/`Onsite`/`MarketCloseout`）、5 份 Service 实现 + 索引 + CHECK | 1,546 / 1,548 | **重命名去前缀（绝不删除）**；同步更新 `PublicationConsentAndBatchTest:356` XML 断言 | **A** |
| `slice1_application_status` | `application_status` | `FoodMarket.java:64`、`FoodMarketMapper.xml`、`MarketLifecycleServiceImpl`、`ActivityAdmissionServiceImpl:618` + 索引 + CHECK | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_public_status` | `public_status` | `FoodMarket.java:67`、`FoodMarketMapper.xml`、`MarketCloseoutMapper.xml:106`、`MarketLifecycleServiceImpl`、`MarketCloseoutServiceImpl` + 索引 + CHECK | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |
| `slice1_demo_data_flag` | `demo_data_flag` | `FoodMarket.java:70`、`FoodMarketMapper.xml`、`MarketCloseoutMapper.xml:101`、`MarketLifecycleServiceImpl:212,598,730` | 1,546 / 1,548 | **重命名去前缀（绝不删除）** | **A** |

> **技术提醒（给第 2 步）**：① MySQL 8.4 对被 CHECK 引用的列直接 `RENAME COLUMN` 会报错，必须**先 DROP 对应 6 条 CHECK → RENAME 11 列 → 用新列名重建 6 条等价 CHECK**；② 不可修改历史 `V3__slice1_org_market.sql`（`Slice1SchemaContractTest` 断言历史 V3 文件内容不变）；③ `FoodMarketMapper.java` 方法名（如 `selectSlice1ByRefForUpdate`）属于内部代码风格，可保持方法名不变或同步改名，不强求为避引入不必要波及，核心是把 `food_market` 表结构、Entity 字段与 SQL 列名彻底去除 `slice1_` 前缀；④ `Slice3/4/5RuntimeMySqlIT`、`live-admission.test.js`、`live-onsite.test.js` 同步改列名。

#### A-3：删除全库实测 0 写入（100% NULL）的 5 个真僵尸列（净减 5 列）

| 表名.列名 | 类型 | 代码引用证据（精确核实） | 实库只读现状 | 建议与同步改法 | 级别 |
|---|---|---|---|---|---|
| `merchant_certification_review.rectification_closed_at` | `datetime(6) NULL` | **全仓 0 写、0 读、0 XML、0 VO、0 OpenAPI、0 前端、0 测试**；仅 `CertificationReviewEntity.java:22` 挂名声明。 | 99 行中 **0 行非空** | **删除**：先 `DROP CHECK ck_merchant_review_due_close` 再 `DROP COLUMN`；删除 `CertificationReviewEntity.java:22`。 | **A** |
| `merchant_material_structured_field.ai_original_value_summary` | `varchar(1000) NULL` | **全仓 0 写、0 读、0 XML、0 VO、0 OpenAPI、0 前端、0 测试**；仅 `MaterialStructuredFieldEntity.java:18` 挂名声明（AI 原始值实存于 `ai_assistance_result.candidate_result_json`）。 | 789 行中 **0 行非空** | **删除**：无约束依赖，直接 `DROP COLUMN`；删除 `MaterialStructuredFieldEntity.java:18`。 | **A** |
| `ai_assistance_result.uncertainty_summary` | `varchar(1000) NULL` | **全仓 0 写、0 前端消费**；仅 `AiAssistanceResultEntity.java:20` 声明及 `MerchantCertificationServiceImpl.java:2683` 将恒空值赋给 `AiTaskResultVO`；`Slice2RuntimeMySqlIT:527` 明确断言 `doesNotExist()`。 | 135 行中 **0 行非空** | **删除 DB 列与 Entity 字段**，移除 `MerchantCertificationServiceImpl:2683` 无效赋值；**保留 `AiTaskResultVO` 可选属性（默认 `null`）与 `openapi/slice-2.yaml` 不变**，对外 JSON 逐字节等价。 | **A** |
| `ai_assistance_result.conflict_summary` | `varchar(1000) NULL` | 同上（`AiAssistanceResultEntity.java:21`、`MerchantCertificationServiceImpl.java:2684`、`Slice2RuntimeMySqlIT:528`）。 | 135 行中 **0 行非空** | 同上（删除 DB 列、Entity 字段与无效赋值，VO 兼容返回 `null`）。 | **A** |
| `ai_assistance_result.risk_summary` | `varchar(1000) NULL` | 同上（`AiAssistanceResultEntity.java:22`、`MerchantCertificationServiceImpl.java:2685`、`Slice2RuntimeMySqlIT:529`）。 | 135 行中 **0 行非空** | 同上（删除 DB 列、Entity 字段与无效赋值，VO 兼容返回 `null`）。 | **A** |

#### A-4：删除 100% 同行明文派生且全仓 0 读取的纯 AI 味哈希列（净减 1 列）

| 表名.列名 | 类型 | 代码引用证据（精确核实） | 实库只读现状 | 建议与同步改法 | 级别 |
|---|---|---|---|---|---|
| `merchant_material_structured_field.field_value_sha256` | `char(64) NULL` | **全仓 0 读、0 查、0 索引、0 VO/OpenAPI/前端**；仅 `MerchantCertificationServiceImpl.java:1905` 对同表同行 `field_value_summary` 明文多算一遍 SHA-256 写入，及 `Slice2RuntimeMySqlIT.java:1056` 显式插 `NULL`。 | 789 行中 194 行非空，只读核验 **`194/194 (100%)` 严格等于 `SHA2(field_value_summary, 256)`** | **删除（零信息丢失）**：先 `DROP CHECK ck_merchant_structured_sha256` 再 `DROP COLUMN`；删除 `MaterialStructuredFieldEntity.java:17`、`MerchantCertificationServiceImpl.java:1905` 并同步移除 `Slice2RuntimeMySqlIT.java:1056` 中的该列名与 `NULL`。 | **A** |

---

### 模块 B：经核实须**保留**的正常业务设计（绝非无用 AI 味，明确不删）

| 类别与对象 | 代码引用证据（精确核实） | 实库现状 | 保留理由 |
|---|---|---|---|
| **3 个正当安全哈希**：`user_account.password_hash`、`auth_refresh_token.token_hash`、`organizer_member_invitation.invite_code_hash` | `AuthenticationServiceImpl`、`AccountGovernanceServiceImpl`、`OrganizerInvitationServiceImpl` 核心安全校验 | 全量有效 | 防明文口令/令牌/邀请码泄露的正当安全设计。 |
| **`activity_application` 3 个 `*_basis_hash`**：`market_basis_hash`、`certification_basis_hash`、`material_basis_hash` | `ActivityAdmissionServiceImpl:117,211,228-229,308,314,317-318,364,418,420,463-464,482,506-508` **双向积极读写** | 666 行分别非空 666 / 593 / 505 | 业务核心变更指纹，用于检测市集政策、商户资质或报名材料变动并自动触发重检重审，绝不可删。 |
| **`audit_log` 2 个幂等列**：`idempotency_key_hash`、`request_fingerprint` | `RequiredAuditServiceImpl:46-47`、`IdempotencyGuardImpl:41`、`AuditLogMapper.xml:10,14` + `uq_audit_idempotency` | 全系统 20+ 写接口幂等底座 | 支撑全站幂等重放与参数冲突检测（409003）；待另行排期的“独立幂等表”落地后再迁移。 |
| **`merchant.registration_identity_fingerprint`** | `MerchantCertificationServiceImpl:276,1132,1363,1428`、`MerchantCertificationQueryMapper.xml:8,48` | `NOT NULL`，全量非空 | 重复主体查重命中 `IDENTITY_OWNERSHIP_DISPUTED` 的唯一底层判定列（支撑 2026-12-07 20:53 规则例外（2））。 |
| **`file_metadata.object_sha256`** | `CertificationFileServiceImpl:114,177,258,268`、`ActivityAdmissionServiceImpl:434`、前端 3 个上传 API、`openapi/slice-2.yaml` | `NOT NULL`，全量非空 | 私有证照/证据完整性校验与防篡改核心列。 |
| **`ai_assistance_result.is_unverified`、`is_unofficial_simulation`** | 通过 `@TableField` 映射为 `unverified`/`unofficialSimulation`，`MerchantCertificationServiceImpl:586-587,861-862,2686-2687`、`frontend/src/shared/ai.js:3`、`openapi/slice-2.yaml:901,915-916` 强依赖 | `NOT NULL` | 核心合规边界标记（区分人工未验真与模拟结果），绝不可误判为僵尸列。 |
| **全部 11 个 JSON 列**：`candidate_result_json`、`summary_json`、`activity_basis_json`、`recruitment_category_quotas_json`、`recruitment_allowed_merchant_types_json`、`condition_codes`、`material_category_codes`、`certification_snapshot`、`data_json`、`structured_facts`、`snapshot_json` | 经静态读写扫描确认 **11/11 全部被 Service、Mapper XML、VO 或前端组件积极读写**（见静态分析明细） | 全部有效承载业务数据 | 各自承载 OCR 候选项、不可变核验/结案/公开快照、动态配额/规则数组与异构现场事实，属合理文档型字段而非冗余；强行拆关系表反增复杂度与表数。 |

---

### 模块 C：B 级需用户定夺项（第 2 步一项不碰，只列不执行）

| 编号 | 涉及对象与问题 | 代码引用与实库证据 | 建议与为何归 B 级 | 潜在缩减量 |
|---|---|---|---|---|
| **B-1** | `ai_task_input.input_sha256`（`NOT NULL`）与 `ai_task_input.input_summary` | 仅 `MerchantCertificationServiceImpl:548-549` 写入（`input_summary` 为固定模板 `"认证材料 X 的最小输入摘要。"`，`input_sha256` 为快照时刻对象哈希），**全仓 0 处读取**；实库 84/84 行非空，且有 `ck_ai_task_input_sha256`。 | 虽无代码读取，但 84 行均有非空历史值（且关联快照时刻对象列表不可 100% 保证无损重算），按“不得静默丢弃非空业务数据”原则须由用户确认允许丢弃历史值后再删。 | 0 表 / **2 列** |
| **B-2** | `merchant_registration_history.request_fingerprint` | `MerchantCertificationServiceImpl:1450,1649,2372` 与 `MerchantRegistrationGovernanceServiceImpl` 写入，**全仓 0 处读取**；实库 47 行中 46 行与 `audit_log.request_fingerprint` 完全重复，但 **`history_id=6` 1 行在 `audit_log` 未匹配到指纹**。 | 存在 1 条未能与 `audit_log` 对齐的历史指纹，直接删除构成微小历史信息损失，需用户定夺是否允许丢弃或先补齐 `audit_log` 后再删。 | 0 表 / **1 列** |
| **B-3** | `organizer_certification_material.object_sha256` | `OrganizerCertificationServiceImpl:494` 与 `OrganizerCertificationMaterialMapper.xml:7,14,18` 读写，实库 75/75 非空。 | 与 `file_metadata.object_sha256` 语义重复，但组织认证历史 multipart 上传直写本表未关联 `file_metadata` 外键；需待组织材料统一收口至 `file_metadata` 外键体系后再合并消除。 | 0 表 / **1 列** |
| **B-4** | `notification.failure_code` | V17 新增 `notification_channel_delivery.failure_code` 后，主表 `notification.failure_code` 实库 2,327 行 **0 行非空**；但主表绑定 CHECK `ck_notification_failure_state` 且 `openapi/slice-0.yaml:709`、`NoticeViews.java:19` 暴露该字段。 | 涉及 OpenAPI 契约与主表投递状态 CHECK 约束调整，需用户确认主表是否仍保留通道聚合失败码语义。 | 0 表 / **1 列** |
| **B-5** | 10 张 `varchar(64)` 聚簇主键表、33 张双 ID/Ref 表及 `*_ref` 跨表复制（如 `market_ref` 出现于 7 张表） | `food_market_application_policy`、`food_market_lifecycle_history`、`food_market_publication_history`、`market_closeout`、`onsite_deadline_policy`、`organizer_certification_case`/`current`/`history`/`material`、`participation_publication` 共 10 表用随机 `varchar(64)` 作主键；OpenAPI 与前端强依赖 `*_ref`。 | 对外暴露 `*_ref` 防遍历须保留；改造 10 张表聚簇主键为 `bigint AUTO_INCREMENT` 及清理历史表冗余 `*_ref` 涉及大规模外键、Mapper、Service 与数据迁移，须用户择机排期。 | 0 表 / 视去冗余列约 **6–12 列** |
| **B-6** | 9 张专属 `history` / `state_transition` 表与 `audit_log` 并存 | 实库共 9 张专属历史表（合计约 3,787 行）+ `audit_log`（13,358 行）：7 张被业务列表接口或准入游标计算直接读取；**仅 2 张全仓只写不读**——`merchant_qualification_subject_gate_history`（13 列，15 行）与 `merchant_registration_history`（10 列，47 行；仅 `Slice2RuntimeMySqlIT` 查行数）。 | 建议第一优先仅评估合并/下线 2 张“只写不读”表（历史记录先迁入 `audit_log` 保持追溯）；其余 7 张服务真实查询或游标逻辑，强行全合入 `audit_log` 反而降低查询性能与语义清晰度。涉及数据归并、IT 改动与追溯口径，归 B 级。 | **2 张表 / 23 列**（仅收口 2 张只写不读表） |
| **B-7** | 12 张认证相关表（商户双认证镜像表 + 主办方 `current`/`case` 拆分） | `merchant_subject_certification`（20 列）与 `merchant_qualification_certification`（26 列）及两张 `state_transition` 镜像表结构高度重复，造成材料表/复核表双外键 XOR 反模式；主办方 `current`（10 列）+ `case`（14 列）强耦合。 | 跨 Slice 1/2/3/4/5 核心模型重构，涉及上百处 SQL/Java 改写、历史数据迁移及与 `docs/01` 物理落表语义核对，必须由用户明确立项后执行。 | 预计 **3–4 张表 / 约 40–55 列** |

---

## 三、A 级迁移版本规划（V19 起）与同步代码清单

> 严格遵守 Flyway 前向演进规则：**绝不修改 V1–V18 任何历史迁移文件**；每一分组独立一个 Flyway 版本，便于逐个前后对账与定位回归。

| 迁移版本与脚本名 | 对应 A 级项 | 核心 DDL / DML 策略 | 同步代码与测试改动清单 |
|---|---|---|---|
| **`V19__drop_food_market_slice1_duplicate_columns.sql`** | **A-1**（删 `food_market` 5 个平行重复列） | ① 防御性归并 `UPDATE`（仅当 `slice1_*` 非空且与正式列不等时归并，预期 0 行）；② `DROP FOREIGN KEY fk_food_market_slice1_creator`、`DROP INDEX fk_food_market_slice1_creator`；③ `DROP CHECK chk_food_market_slice1_row_presence`；④ `DROP COLUMN` 5 列（`slice1_display_name`、`slice1_market_version`、`slice1_created_by_account_ref`、`slice1_created_at`、`slice1_updated_at`）；⑤ 重建 `chk_food_market_slice1_row_presence`（仅约束非冗余业务列）。 | `FoodMarket.java`、`FoodMarketMapper.xml`、`OnsiteMapper.xml`、`MarketLifecycleServiceImpl.java`、`MarketRecruitmentServiceImpl.java`、`OnsiteServiceImpl.java`；测试：`MarketDisplayNameSyncTest`、`MarketLifecycleEventKeyTest`、`MarketRecruitmentServiceTest`、`OnsiteMobileWorkflowTest`、`Slice3/4/5RuntimeMySqlIT`、`live-admission.test.js`、`live-onsite.test.js`。 |
| **`V20__rename_food_market_slice1_business_columns.sql`** | **A-2**（重命名 `food_market` 11 个唯一业务列去 `slice1_` 前缀） | ① `DROP CHECK` 6 条涉及 `slice1_*` 的约束（`row_presence`、`application`、`fact_order`、`lifecycle`、`public`、`time_order`）；② 单条 `ALTER TABLE food_market` 将 11 列 `RENAME COLUMN slice1_* TO *`；③ 用新正式列名重建 6 条等价 CHECK 约束（并保留 `V18` / `V16` 既有索引语义不变）。 | 同 V19 涉及文件 + `ActivityAdmissionServiceImpl.java`、`MarketCloseoutServiceImpl.java`、`MarketCloseoutMapper.xml`；测试补充更新：`AdmissionConsentFormRevocationTest`、`PublicationConsentAndBatchTest`（L356）、`MarketHistoryTest`。 |
| **`V21__drop_zero_write_zombie_columns.sql`** | **A-3**（删 5 个 100% NULL 真僵尸列） | ① `ALTER TABLE merchant_certification_review DROP CHECK ck_merchant_review_due_close, DROP COLUMN rectification_closed_at`；② `ALTER TABLE merchant_material_structured_field DROP COLUMN ai_original_value_summary`；③ `ALTER TABLE ai_assistance_result DROP COLUMN uncertainty_summary, DROP COLUMN conflict_summary, DROP COLUMN risk_summary`。 | `CertificationReviewEntity.java`（删 `rectificationClosedAt`）、`MaterialStructuredFieldEntity.java`（删 `aiOriginalValueSummary`）、`AiAssistanceResultEntity.java`（删 3 属性）、`MerchantCertificationServiceImpl.java:2683-2685`（移除 3 行恒空赋值；**保留 `AiTaskResultVO` 3 字段返回 `null` 与 `openapi/slice-2.yaml` 不变**）。 |
| **`V22__drop_redundant_derived_hash_column.sql`** | **A-4**（删 `field_value_sha256`） | `ALTER TABLE merchant_material_structured_field DROP CHECK ck_merchant_structured_sha256, DROP COLUMN field_value_sha256`。 | `MaterialStructuredFieldEntity.java`（删 `fieldValueSha256`）、`MerchantCertificationServiceImpl.java:1905`（删除无效哈希写入）、`Slice2RuntimeMySqlIT.java:1056`（更新种子 `INSERT` 移除该列）。 |

---

## 四、每项执行前后的对账方法（可执行 SQL 规范）

第 2 步执行每条迁移前后必须按以下口径留存只读对账证据，**凡执行前发现与预期不一致（如非空僵尸列 > 0、双列未归并差异 > 0、哈希与明文不匹配 > 0），立即停下该项并降级为 B 级**：

1. **V19（A-1：`food_market` 5 个平行重复列）**：
   - **执行前对账**：
     ```sql
     SELECT COUNT(*) AS total_rows,
            SUM(NOT (display_name <=> slice1_display_name)) AS diff_name,
            SUM(slice1_market_version IS NOT NULL AND version <> slice1_market_version) AS diff_ver,
            SUM(slice1_created_at IS NOT NULL AND created_at <> slice1_created_at) AS diff_cat,
            SUM(slice1_updated_at IS NOT NULL AND updated_at <> slice1_updated_at) AS diff_uat
     FROM food_market;
     SELECT SUM(fm.slice1_created_by_account_ref IS NOT NULL
            AND NOT (ua.account_ref <=> fm.slice1_created_by_account_ref)) AS diff_creator
     FROM food_market fm LEFT JOIN user_account ua ON ua.account_id = fm.created_by_account_id;
     ```
     *门禁*：上述 5 个 `diff_*` 必须全为 `0`；如有非 `0` 逐行列出并中止删除。另记 `COUNT(*)` 及 `BIT_XOR(CRC32(CONCAT_WS('|', market_id, market_ref, display_name, version)))` 基线校验和。
   - **执行后对账**：核对 `food_market` 行数不变、`information_schema.columns` 中该 5 列不存在、`BIT_XOR(CRC32(...))` 校验和与迁移前逐位一致，且 `food_market` 列数由 `34 → 29`。
2. **V20（A-2：`food_market` 11 个业务列去前缀重命名）**：
   - **执行前对账**：记录 `COUNT(*)`、11 列各自非空数及 `BIT_XOR(CRC32(CONCAT_WS('|', market_id, slice1_lifecycle_status, slice1_application_status, slice1_public_status, slice1_region_code, slice1_venue_summary)))`。
   - **执行后对账**：核对 `information_schema.columns` 中 `table_name='food_market' AND column_name LIKE 'slice1_%'` 计数为 **`0`**；用新列名重算 11 列非空数与 `BIT_XOR(CRC32(...))`，必须与迁移前 100% 相等；核对 6 条重建 CHECK 与 3 条复合索引均生效。
3. **V21（A-3：5 个零写入僵尸列）**：
   - **执行前对账**：
     ```sql
     SELECT COUNT(*) AS review_rows, SUM(rectification_closed_at IS NOT NULL) AS nn_closed FROM merchant_certification_review;
     SELECT COUNT(*) AS sf_rows, SUM(ai_original_value_summary IS NOT NULL) AS nn_ai_orig FROM merchant_material_structured_field;
     SELECT COUNT(*) AS ai_rows, SUM(uncertainty_summary IS NOT NULL) AS nn_u, SUM(conflict_summary IS NOT NULL) AS nn_c, SUM(risk_summary IS NOT NULL) AS nn_r FROM ai_assistance_result;
     ```
     *门禁*：5 个 `nn_*` 必须全为 **`0`**。
   - **执行后对账**：三表行数严格不变，5 列从 `information_schema.columns` 消失，审单台/AI 任务读取接口返回 JSON 与迁移前一致。
4. **V22（A-4：`field_value_sha256`）**：
   - **执行前对账**：
     ```sql
     SELECT COUNT(*) AS total_rows,
            SUM(field_value_sha256 IS NOT NULL) AS nn_sha,
            SUM(field_value_sha256 IS NOT NULL AND (field_value_summary IS NULL OR LOWER(field_value_sha256) <> SHA2(field_value_summary, 256))) AS mismatch_cnt
     FROM merchant_material_structured_field;
     ```
     *门禁*：`mismatch_cnt` 必须为 **`0`**。
   - **执行后对账**：表行数与 `field_value_summary` 非空数及校验和完全不变，`field_value_sha256` 与 `ck_merchant_structured_sha256` 已移除。

---

## 五、预计可减少的表数与字段数统计

| 阶段 | 表数变化（基线 58 张） | 字段数变化（基线 715 列） | 核心去 AI 味收益 |
|---|---|---|---|
| **A 级执行后（本轮 V19–V22）** | **-0 张**（保持 58 张） | **-11 列**（715 → **704 列**）<br>另 **重命名 11 列** | `food_market` 16 个 `slice1_*` 临时切片味 **100% 清零**；删除 5 个全库 0 写入真僵尸列与 1 个纯派生冗余哈希列；零数据丢失、零对外契约破坏。 |
| **B 级若获用户批准（后续分期）** | 预计 **-5 至 -6 张**<br>（B-6 减 2 张 + B-7 减 3–4 张） | 预计再减 **73 至 94 列**<br>（B-1..B-4 减 5 列 + B-5 减 6–12 列 + B-6 减 23 列 + B-7 减 40–55 列，已去重 B-2 与 B-6 重叠的 1 列） | 根治认证多套镜像表、10 张 `varchar` 聚簇主键表及只写不读历史表膨胀（需用户按业务演进节奏单独授权立项）。 |

---

## 六、与 `docs/01-产品需求与业务规则.md` 的冲突点单列说明

> 本方案严格遵守“**不修改 `docs/01` 原文，冲突处单列等定夺**”铁律。

1. **A 级全部项（V19–V22）与 `docs/01` 无冲突**：全部属于底层实现重复列、切片开发遗留命名、0 写入僵尸列及同表派生哈希清理，不改变任何业务角色、状态机语义、审批门禁或对外展示字段。
2. **B 级项涉及的 `docs/01` 边界与潜在冲突点**：
   - **B-7 合并认证表**：`docs/01` 要求商户主体认证与经营资质认证保持双轨独立效力及单向联动，并与主办方组织认证分离；若未来物理合并为单表需通过类型列严格保持逻辑双轨约束，须用户确认是否接受物理模型变更。
   - **B-6 合并历史/状态变迁表**：`docs/01` 要求注册、认证、市集生命周期与公开变更全过程不可覆写追溯；若下线 2 张只写不读表并收口至 `audit_log`，须先确认历史追溯查询口径不丢失事件细分语义。
   - **保留项提示（JSON 快照与 `*_ref`）**：`docs/01` 明确要求活动准入资格核验、结束检查与公开历史保留当时的不可变快照（不能为精简列数而删除 11 个业务 JSON 列）；`docs/04` 安全底线要求外部接口不暴露自增主键（不能删除 `*_ref` 外部标识体系）。
