# Stage 4《SLICE-2-实施设计包》正式批准 / 正式冻结

> 文档状态：`正式批准 / 正式冻结`
> 编制日期：2026-08-20
> 正式批准日期：2026-08-20
> 适用阶段：Stage 4 / Slice 2 后端实施设计
> `DESIGN_APPROVAL=GRANTED`
> `DESIGN_FREEZE=YES`
> `BACKEND_IMPLEMENTATION_AUTHORIZED=YES`
> `CHAT_INDEPENDENT_REVIEW=A`

## 0. 正式批准状态、职责与停止边界

本文件是 GPT Work 编制并经 Chat 独立审查以 A 通过的 Slice 2 后端实施设计，现已正式批准、正式冻结并授权后端实现。流程记录为：

`GPT Work 形成 S2 候选 → Chat 独立审查 → A 且无剩余缺陷 → 正式批准/冻结 → Codex 后端实现`

本次落盘仅修改本文件允许的治理状态与格式，并按既有正式流程在 `WORK-RESULT.md` 末尾追加批准记录；不修改正式需求、`ARCHITECTURE.md`、`DATABASE.md`、`API.md`、`SECURITY.md`，不修改 Slice 0 / Slice 1 冻结合同，不创建迁移 SQL、OpenAPI 文件、代码、测试文件、补丁或备份，不执行 Git 暂存、提交或推送，不进入 Slice 3。

本设计中的“必须”“不得”“仅可”用于约束后续 Codex 实现；任何与既有正式文件不一致的内容不得由实现阶段自行解释，须回到正式审查与批准流程。

## 1. Slice 2 目标、正式范围与完成边界

### 1.1 目标

在已冻结的身份、组织、市场范围、通知、待办、审计、文件基础能力上，完成平台食品商户的：

1. 商户注册及注册身份/类型治理；
2. 商户主体认证；
3. 商户资质认证；
4. 文件材料、结构化字段和追加历史；
5. AI/OCR/规则辅助、非官方模拟和人工接管；
6. 认证相关待办、通知和审计事实；
7. 面向后续活动申请的最小当前有效摘要查询能力。

### 1.2 正式业务范围

Slice 2 只覆盖以下正式模块及需求编号：

| 正式模块 | 需求范围 | 本候选覆盖 |
|---|---|---|
| 商户注册 | `FR-MER-REG-01` 至 `FR-MER-REG-04` | 固定食品商户、食品摊贩两种正式类型；注册、补正、重复/归属争议、类型核对、注册完成和下一步提示 |
| 商户主体认证 | `FR-MER-CERT-01` 至 `FR-MER-CERT-06` | 首次认证、补正、人工结论、正常更新、重新认证、当前有效性和最小摘要 |
| 商户资质认证 | `FR-MER-QUAL-01` 至 `FR-MER-QUAL-06` | 固定食品商户及食品摊贩分支材料、主体有效门禁、人工结论、更新/重新认证和适用暂停 |
| AI 辅助 | `FR-AI-01` 至 `FR-AI-05` | 提取、置信度/冲突/风险、人工修正、非官方模拟、失败降级和留痕 |
| 横切能力 | `NOTICE`、`AUDIT`、`TENANT` | 复用现有通知、待办、审计、账号及组织/市场范围校验，不创建新角色 |

正式材料范围严格为：

`MAT-FS-001—004、MAT-FQ-001—004、MAT-VS-001—003、MAT-VQ-001—003`。

其中：

- `FS` 是固定食品商户主体材料；`FQ` 是固定食品商户资质材料；
- `VS` 是食品摊贩主体材料；`VQ` 是食品摊贩资质材料；
- 不收集 `MAT-NC` 禁止材料；不收集 `MAT-ACT` 活动材料；
- `FQ-004` 是人工确认的最低结构化资质摘要，可作为后续活动的受控摘要来源，但不暴露主体认证原件；
- 食品摊贩资质摘要只能作为后续活动匹配输入，不能代替后续活动适用性判断。

### 1.3 主流程与完成边界

正式主流程为：

`已登录食品商户 → 选择商户类型并注册 → 提交主体材料 → AI/规则辅助（可失败）→ 人工审查/补正/结论 → 主体当前有效 → 提交对应资质材料 → AI/规则辅助（可失败）→ 人工审查/补正/结论 → 主体与资质均当前有效`

以下规则是完成门禁：

1. 注册不等于主体认证；主体认证不等于资质认证。
2. 资质认证只能在主体认证当前有效时进入有效结论门禁。
3. AI 任何失败、超时、低置信度、未识别或冲突均转人工，不得阻止人工继续，不得直接改变正式认证结论。
4. 正常更新保留旧的当前有效事实，直至新版本人工结论生效；重新认证从当前不可用事实开始，不得自动恢复活动资格。
5. 主体失效、过期、撤销或重大变更影响未来流程；不得由 Slice 2 自动撤销、删除或恢复活动申请。
6. 认证原件和 AI 细节不得通过后续活动越权披露；后续活动只可获得当前有效性、版本、日期、类型和必要人工确认摘要。

### 1.4 明确排除

本候选不实现、不设计为可提前调用的 Slice 3 能力：

- `APP` 活动申请；
- `REVIEW` 活动审核；
- `VENDOR` 活动商户报名/活动供应商关系；
- `DECISION` 活动决定、现场责任指定、现场适用性最终判断；
- 活动材料 `MAT-ACT`；
- 活动级商户资格恢复、活动级自动撤销、跨租户商户检索；
- 新业务角色、新审批层级、万能 CRUD、万能状态修改、万能跨租户查询。

Slice 2 只提供受控的内部 `CertificationSummaryQuery`，供已获批准的后续活动模块读取最小摘要；不会实现 Slice 3 调用方。

## 2. 正式输入依据与权威顺序

### 2.1 本轮采用的正式输入

本候选以当前项目内正式文件为输入，重点依据如下：

1. `需求分析/docs/06-MVP优先级与实施切片.md`：切片范围、前置条件、完成门禁、Slice 3 隔离；
2. `需求分析/docs/05-功能模块与MVP需求.md`：`MER-REG`、`MER-CERT`、`MER-QUAL`、`AI` 需求及验收语义；
3. `需求分析/docs/02-业务规则与审核边界.md`：角色、人工最终判断、最小披露、租户/组织边界；
4. `需求分析/docs/02A-材料清单与适用规则.md`：正式材料、适用条件、禁止材料和披露矩阵；
5. `需求分析/docs/03-端到端业务流程.md`：注册、主体认证、资质认证、AI 辅助流程；
6. `需求分析/docs/04-业务状态与异常规则.md`：注册、认证、AI 状态和异常恢复语义；
7. `需求分析/docs/08-详细验收场景规范与编号规则.md` 至 `14-阶段2F覆盖结论与技术设计准入门禁.md`：验收编号、负向边界、追踪和准入结论；
8. `架构与详细设计/docs/SLICE-0-实施设计包.md`：Slice 0 冻结合同；
9. `架构与详细设计/docs/SLICE-1-实施设计包.md`：Slice 1 冻结合同及可复用横切/文件/组织市场边界；
10. `架构与详细设计/docs/ARCHITECTURE.md`、`DATABASE.md`、`API.md`、`SECURITY.md`：架构、数据、API、安全正式基线；
11. 当前已有 `V1` 至 `V4` Flyway 迁移及现有 Java 共性实现：只用于确认既有工程事实，不改变其正式语义。

### 2.2 权威顺序

发生歧义时按以下顺序处理：

1. 已批准的正式需求、业务规则、材料和验收门禁；
2. 已批准的 Slice 0 / Slice 1 冻结合同；
3. `SECURITY.md`、`DATABASE.md`、`ARCHITECTURE.md`、`API.md` 共性工程合同；
4. 现有数据库迁移和 Java 共性实现事实；
5. 本候选中的实现补充。

低层实现事实不得反向改写上位业务规则。若以上层级存在实质冲突，本候选停止，不以新状态、新角色或新流程自行解决。

## 3. 复用 Slice 0 / Slice 1 的冻结能力

### 3.1 必须直接复用

Slice 2 必须复用以下已冻结能力，不重新设计：

- `Result<T>` 的 `code/msg/data` 外层结构，成功 `code=200`；
- `BusinessException`、现有 `ErrorCode`、`GlobalExceptionHandler`；
- `X-Request-Id` 响应头、MDC 和请求链路日志；
- `IdempotencyGuard` 及 MySQL 审计幂等元数据；
- `ScopeGuard`、服务器侧账号/角色/组织/市场事实校验；
- `RequiredAuditService` 同事务追加审计；
- `TodoService.createRequired` 同事务创建必须待办；
- `PostCommitSupportService` 提交后发送通知；
- `PrivateObjectStore` 及私有 S3/MinIO 适配器；
- 现有账号、固定五个正式角色、组织和市场范围锚点；
- `pageNum/pageSize`、PageHelper、业务 `XxxListVO` 分页返回；
- MySQL/InnoDB、Flyway、MyBatis/MyBatis-Plus、`java.time`、`@Slf4j`；
- 当前审计中的 `request_fingerprint`、`idempotency_scope`、`idempotency_key_hash` 语义。

### 3.2 不得绕过的 Slice 1 边界

- `organizer`、`food_market`、组织认证和市场认证现有表及其历史只能按既有模块所有权读写；
- Slice 2 不得直接修改组织认证、市场生命周期、活动审核、现场或决定表；
- `ORGANIZER_ADMIN`、`ORGANIZER_STAFF` 不因 Slice 2 获得平台认证结论或认证原件权限；
- `PLATFORM_ADMIN` 仅执行平台治理/争议处理，不成为日常认证审核角色；
- `PLATFORM_CERT_REVIEWER` 执行主体及资质认证最终人工结论；
- `FOOD_MERCHANT` 只能访问本人、本商户的注册、认证草稿、补正和本人原件；
- 不新增角色，不把逐场责任指定改写为系统角色。

### 3.3 Slice 3 读取边界

后续活动模块如需读取商户认证，只能调用内部受控查询，得到：

`merchantType、registrationCompleted、subjectCurrentEffect、qualificationCurrentEffect、qualificationUsable、qualificationApplicabilityGate、certificationVersion、effectiveAt、expiryAt、minimumStructuredSummary、manualConclusionSummary`

不得得到认证原件、完整材料清单、AI 原始输出、内部风险细节、其他租户活动历史或跨商户全文搜索结果。`qualificationUsable=false` 且 `qualificationApplicabilityGate` 为主体失效暂停或主体恢复待重检时，必须返回“不适用/不可用”业务结果；主体恢复不得清除该门禁，只有平台认证审核员人工重检后才能改变门禁或进入其他正式结果。

## 4. 模块、数据和服务所有权

### 4.1 Merchant Certification 模块所有权

Slice 2 的 `merchant-certification` 模块拥有并负责：

- 商户注册及注册历史；
- 商户主体认证、资质认证当前视图和版本历史；
- 认证材料业务事实、结构化字段、材料版本；
- 认证人工审查、日常补正处理、结论和状态转换历史；
- AI 任务、输入快照、辅助结果和人工修正留痕；
- 商户认证的有效性门禁和最小摘要生成。

该模块不得写入组织认证、市场生命周期、活动报名、活动审核、现场或决定数据。

### 4.2 Cross-cutting 所有权

横切模块继续拥有：

- `file_metadata`、`merchant_certification_material_file_link`（逻辑 `certification_material_file_link` 的商户物理部分）文件元数据/材料文件关联和私有对象存储适配；
- 正式 cross-cutting `correction_record` 的历史受控更正原语义（仅原事实错误、新证据、错误关联）；
- 通知、待办、审计追加；
- 请求链路、幂等和异常统一处理。

横切模块不得直接修改认证业务结论、认证状态或 AI 结果；业务模块通过正式 Service 用例调用横切服务。Merchant Certification 拥有认证材料业务事实，但不拥有横切文件元数据或文件关联表，也不直接使用其 Mapper。

### 4.3 统一正式逻辑实体与 S1/S2 物理映射

正式 `DATABASE.md` 的逻辑 `certification_material` 与 `certification_review` 是统一逻辑模型，覆盖主办组织认证、商户主体认证和商户经营资质认证。本候选采用受控物理映射：

- Slice 1 已冻结的组织认证物理表是统一逻辑模型的组织部分；
- Slice 2 只新增商户主体/经营资质部分的候选物理表，不替代正式逻辑实体；
- Slice 2 不修改、不迁移、不回填、不重新命名、不重构 Slice 1 已冻结组织认证表；
- 为避免同名误解，Slice 2 候选物理表使用 `merchant_` 前缀；`Merchant Certification` 的 Entity/Mapper 只映射这些商户物理表；
- `file_metadata` 与 `merchant_certification_material_file_link` 即使当前工程尚未物理化，也只能作为 cross-cutting 前向扩展，由正式文件 Service/接口提供，且 link 必须真实 FK 到 `merchant_certification_material`，不能由 Merchant Certification 重新定义或复制 S1 文件链路。

因此，本候选的“统一正式逻辑实体 → S1 组织物理部分 + S2 商户物理部分”不是对 `DATABASE.md` 逻辑实体的拆分或改写，而是对既有冻结物理实现和本 Slice 新增物理实现的所有权映射。

### 4.4 读取边界

认证模块只按最小必要原则读取账号、文件元数据、组织/市场上下文。列表、过滤、排序、分页、总数统计前必须先完成服务器侧范围判定；不得先查全量再内存过滤，不得接受客户端 `tenantId`、角色声明或缓存作为最终授权事实。

## 5. 状态、当前视图与历史事实

### 5.1 注册状态

注册状态严格使用正式状态，不增加其他业务状态：

`注册处理中`、`信息需要更正`、`注册完成`、`身份归属争议处理中`、`商户类型变更核对中`、`本次注册未成立`。

“恢复使用”是转移到正式注册状态的动作，不是新增长期状态。注册状态只表达注册事实，不表达认证有效性。

### 5.2 认证双维度模型

主体认证和资质认证均使用两个独立维度：

**当前有效性 `currentEffectStatus`** 仅允许：

`NOT_SUBMITTED`、`APPROVED_VALID`、`REJECTED`、`INVALIDATED`

**处理进度 `processKind/processStatus`** 仅允许：

- `processKind`：`FIRST`、`CORRECTION`、`NORMAL_UPDATE`、`REAUTHENTICATION`；
- `processStatus`：`IN_REVIEW`、`CORRECTION_REQUIRED`、`CLOSED`。

不得把过期、撤销、重大变更、正常更新处理中、重新认证处理中增加为新的 `currentEffectStatus`。其表达方式为：

| 正式语义 | 当前有效性 | 处理维度/原因 |
|---|---|---|
| 首次提交/审核中 | `NOT_SUBMITTED` 或既有当前值 | `FIRST + IN_REVIEW` |
| 需要补正 | 保持原当前有效性 | `CORRECTION + CORRECTION_REQUIRED` |
| 正常更新 | `APPROVED_VALID` | `NORMAL_UPDATE + IN_REVIEW`，旧版本继续有效 |
| 重新认证 | `NOT_SUBMITTED`、`REJECTED` 或 `INVALIDATED` | `REAUTHENTICATION + IN_REVIEW`，当前资格不可用 |
| 过期 | `INVALIDATED` | `INVALIDATION_REASON=EXPIRED` |
| 撤销 | `INVALIDATED` | `INVALIDATION_REASON=REVOKED` |
| 重大变更 | `INVALIDATED` | `INVALIDATION_REASON=SUBSTANTIVE_CHANGE` |
| 首次 `FIRST` 人工不通过 | `REJECTED` | 关闭首次处理；本次认证当前事实为不通过 |
| `NORMAL_UPDATE` 人工不通过且旧认证依据仍成立 | `APPROVED_VALID` | 只关闭本次更新并追加人工不通过事实；旧版本继续有效 |
| `NORMAL_UPDATE` 人工不通过且旧认证已失效 | `INVALIDATED` | 记录 `EXPIRED`、`REVOKED` 或 `SUBSTANTIVE_CHANGE` 的准确原因；不得以更新不通过本身替代失效事实 |
| `REAUTHENTICATION` 人工不通过 | 保持重新认证前已有的 `NOT_SUBMITTED`、`REJECTED` 或 `INVALIDATED` | 关闭本轮重新认证并追加人工不通过事实；不得无条件覆盖进入前的非有效效力事实 |
| 人工通过 | `APPROVED_VALID` | 关闭本次处理并生成当前版本 |

认证人工结论只允许：`CORRECTION_REQUIRED`、`APPROVED`、`REJECTED`。`REJECTED` 是本次人工处理结论，不是无条件写入 `currentEffectStatus` 的映射；当前效力必须按 `processKind` 和旧认证事实计算。资质自身当前效力与主体依赖适用门禁分开保存：`qualification.currentEffectStatus=APPROVED_VALID` 且 `subjectApplicabilityGate=CLEAR` 才能支撑后续资格；`SUBJECT_INVALID_SUSPENDED` 表示资质自身仍可有效但因主体无效暂停适用，`SUBJECT_RECHECK_REQUIRED` 表示主体已经恢复但资质尚未人工重检。这两个门禁值是正式“因主体认证无效暂停适用”的持久化技术映射，不是新增 `currentEffectStatus`、`processKind` 或第三套业务状态机。

### 5.3 当前视图与追加历史

- 当前视图表保存每个商户每类认证的当前有效性、当前处理进度、当前版本和当前人工结论；
- 版本表保存每次认证事实和材料版本，禁止覆盖历史；
- 状态转换表只追加，记录前值、后值、维度、原因、操作者、请求 ID、发生时间和关联处理版本；
- 人工审查、日常补正、AI 输入/结果、文件关联、审计和待办均保留追加事实；
- 日常认证补正严格闭合为：`merchant_certification_review(CORRECTION_REQUIRED)` → `PROCESSING_PROGRESS` 迁移 → 新 `merchant_certification_material`/材料版本追加 → 再次人工审核；不得写入正式 cross-cutting `correction_record`；
- 只有发生“原事实错误、新证据、错误关联”的历史受控更正时，才按正式 `DATABASE.md` 语义使用 cross-cutting `correction_record`，不将其当作日常补正表；
- 主体认证失效时，资质当前行必须在同一事务中持久化 `subjectApplicabilityGate=SUBJECT_INVALID_SUSPENDED`；主体恢复时只允许持久化为 `SUBJECT_RECHECK_REQUIRED` 并生成重检待办，不能自动写回 `CLEAR`；
- 主体失效、主体恢复、人工重检和重检最终结果均追加到独立 `merchant_qualification_subject_gate_history`/审计；只有资质自身正式效力或处理进度变化，才分别追加既有 `EFFECTIVENESS`/`PROCESSING_PROGRESS` 转换历史；
- 当前视图不是历史真相，历史表不是可任意修改的事件日志；二者必须在同一 MySQL 事务中更新/追加；
- `version` 用于乐观并发控制；当前行更新必须带预期版本或等价的条件更新。

## 6. 物理数据库设计候选

### 6.1 迁移前提

当前已确认正式迁移为 `V1` 至 `V4`。后续实现前必须重新核对实际 `flyway_schema_history` 和文件目录；若当前最新版本不是 `V4`，必须按实际最新版本重新编号并停止执行旧编号迁移。不得修改或重写既有迁移。

本候选建议新增一个前向迁移：

`V5__slice2_merchant_certification_ai.sql`

名称仅为候选，不在本轮创建 SQL 文件。若实际迁移规模需要拆分，只能继续使用递增前向迁移，且每个迁移必须可独立审查。

### 6.2 新增逻辑实体对应的商户物理表与横切前向扩展

| 候选物理表/逻辑实体映射 | 责任 | 关键关系 |
|---|---|---|
| `merchant` | 商户注册当前视图 | 唯一归属账号、商户类型、注册身份摘要、当前注册状态、版本 |
| `merchant_registration_history` | 注册/类型/归属争议追加历史 | `merchant_id`、前后状态、事件原因、操作者 |
| `merchant_subject_certification`（逻辑 `subject_certification`） | 主体认证当前及版本入口 | `merchant_id`、认证版本、双维度状态、当前结论 |
| `merchant_qualification_certification`（逻辑 `qualification_certification`） | 资质认证当前及版本入口 | `merchant_id`、认证版本、双维度状态、当前结论 |
| `merchant_subject_certification_state_transition` | 主体状态转换历史 | 认证版本、状态维度、前后值、原因 |
| `merchant_qualification_certification_state_transition` | 资质状态转换历史 | 认证版本、状态维度、前后值、原因 |
| `merchant_qualification_subject_gate_history` | 资质主体依赖技术门禁追加历史 | 资质 FK、主体认证/版本 FK、gate 前后值、触发/原因、操作者/来源、时间、请求 ID；不含 `state_dimension_code` |
| `merchant_certification_material`（逻辑 `certification_material`） | 商户主体/资质类型化材料事实 | 只能关联一个商户主体或资质认证；`mat_code`、版本、适用性 |
| `merchant_material_structured_field`（逻辑 `material_structured_field`） | 允许的最小结构化字段 | 商户材料、封闭字段代码、值/哈希、人工确认标记 |
| `merchant_certification_review`（逻辑 `certification_review`） | 商户主体/资质人工审查和结论 | 审核人、结论、补正范围、`rectification_due_at`、理由、时间 |
| `ai_processing_task` | AI/规则辅助任务 | 认证版本、任务类型、状态、开始/结束/失败原因 |
| `ai_task_input` | AI 输入快照及材料关联 | 任务、材料版本、输入摘要/哈希；不得存禁止材料 |
| `ai_assistance_result` | AI 非正式辅助结果 | 任务、候选 JSON、置信度、风险/冲突、未核验标记 |
| `file_metadata`（cross-cutting） | 私有对象元数据 | 对象引用、MIME、长度、SHA-256、技术生命周期；不属于 Merchant Certification |
| `merchant_certification_material_file_link`（cross-cutting，逻辑 `certification_material_file_link`） | Slice 2 商户材料与对象类型化关联 | `file_metadata` 外键 + `merchant_certification_material` 外键；不属于 Merchant Certification |

`notification`、`todo_item`、`audit_log` 已由 Slice 0 基础迁移创建，本候选只规定调用关系，不重复建表。若当前工程尚未物理化 `file_metadata` / 文件关联，`file_metadata` 与 `merchant_certification_material_file_link` 只能作为 cross-cutting 前向扩展在迁移中新增；Merchant Certification 不得创建同义表、直接拥有其 Entity/Mapper，或重做 Slice 1 文件链路。`merchant_certification_material_file_link` 是正式逻辑 `certification_material_file_link` 的商户物理部分，不是第二套业务语义。

### 6.3 公共物理约束

所有新增表必须使用 MySQL/InnoDB、`DATETIME(6)`、显式字符集/排序规则、外键和 `CHECK` `ENFORCED`。业务事实只持久化在 MySQL；Redis 不参与当前视图、授权、Session、审计、AI 结果或幂等事实。

所有业务外部引用使用不透明字符串，并在数据库和 Service 双重校验前缀/格式：

- 商户：`mer_[0-9a-f]{32}`；
- 主体认证：`scert_[0-9a-f]{32}`；
- 资质认证：`qcert_[0-9a-f]{32}`；
- 材料：`mat_[0-9a-f]{32}`；
- AI 任务：`ai_[0-9a-f]{32}`；
- 对象：`obj_[0-9a-f]{32}`。

内部数据库自增/数值主键不得直接作为 API 资源标识。所有新增当前表必须有 `created_at`、`updated_at`、`version`，并使用不可变创建时间、显式更新版本。

### 6.4 `merchant` 与注册历史

`merchant` 至少包含：

- `merchant_id`、`merchant_ref`；
- `account_id`，外键到现有 `user_account`；
- `merchant_type_code`，仅 `FIXED_FOOD_MERCHANT`、`FOOD_STALL`；
- 最低注册身份字段和其脱敏/摘要字段；
- `registration_status_code`，仅使用 5.1 状态；
- `registration_completed_at`、`dispute_reason_code`、`version`。

必须保证一个账号在同一有效归属规则下不能无界创建重复商户。重复/归属争议不得仅按相似名称自动合并，不得披露其他主体身份。去重所需的规范化值只能保存最小必要摘要或单向指纹，不能把完整敏感证件作为跨租户搜索字段。

`merchant_registration_history` 追加注册提交、补正、类型核对、争议和结论事实，至少记录前后状态、事件原因、操作者、`request_id`、时间和请求指纹。

### 6.5 两类认证表

`merchant_subject_certification` 与 `merchant_qualification_certification`（分别映射正式逻辑 `subject_certification` 与 `qualification_certification`）均至少包含：

- 外部引用、`merchant_id`、`certification_version`；
- `current_effect_status_code`；
- `process_kind_code`、`process_status_code`；
- `decision_code`、`decision_reason`、`decided_by_account_id`、`decided_at`；其中 `decision_code=REJECTED` 表示本次人工处理结论，不等价于无条件写入 `current_effect_status_code=REJECTED`；
- `invalidation_reason_code`，仅 `EXPIRED`、`REVOKED`、`SUBSTANTIVE_CHANGE` 或空；
- `effective_at`、`expires_at`、`version`。

当前版本唯一性必须通过商户、认证类型和当前标记的数据库唯一约束实现；不得只依赖 Service 查询后插入。历史版本使用 `(merchant_id, certification_version)` 唯一约束。

资质认证创建/提交及人工通过前必须在同一事务中确认主体当前 `APPROVED_VALID`，并确认资质当前行的持久化 `subject_applicability_gate_code=CLEAR`。后续查询和摘要以 MySQL 中的主体当前事实、资质自身效力和资质依赖门禁共同判断，不能相信客户端提交的主体状态快照或只在运行时重新推导。主体失效时资质保留历史，资质自身效力不被错误覆盖，但当前行必须进入 `SUBJECT_INVALID_SUSPENDED`；主体恢复只转为 `SUBJECT_RECHECK_REQUIRED`，不得自动恢复。

`merchant_qualification_certification` 增加以下技术门禁字段：

- `subject_applicability_gate_code`：`CLEAR`、`SUBJECT_INVALID_SUSPENDED`、`SUBJECT_RECHECK_REQUIRED`；这是正式“因主体认证无效暂停适用”的物理映射，不是新增业务状态；
- `subject_gate_changed_at`、`subject_gate_reason_code`、`subject_gate_subject_certification_version`；用于保存进入暂停/恢复待重检的原因、时间和主体版本；原因闭集为 `SUBJECT_CERT_INVALIDATED`、`SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED`、`MANUAL_RECHECK`；
- `subject_gate_last_reviewed_at`、`subject_gate_last_reviewed_by_account_id`；用于保存平台认证审核员最近一次人工重检事实。

数据库必须通过 `CHECK ENFORCED` 保证门禁闭集和关联完整性：门禁为 `SUBJECT_INVALID_SUSPENDED` 或 `SUBJECT_RECHECK_REQUIRED` 时，主体认证版本、变更时间和原因不能为空；门禁为 `CLEAR` 时不得把当前暂停原因伪装成有效阻断，历史原因只能留在追加转换/审计记录；人工重检人和时间只能在人工重检事务中写入。门禁字段不得由客户端提交或由缓存恢复。

其中资质自身 `current_effect_status_code` 仍独立表达 `APPROVED_VALID`、`REJECTED` 或 `INVALIDATED`。`APPROVED_VALID + SUBJECT_INVALID_SUSPENDED` 表示资质自身尚可能有效但被主体依赖门禁暂停；`INVALIDATED + SUBJECT_INVALID_SUSPENDED` 表示资质自身已非有效，同时仍保留本次主体失效导致的暂停事实；`INVALIDATED + CLEAR` 则表示当前没有主体依赖阻断但资质自身已过期/失效/撤销等。`SUBJECT_RECHECK_REQUIRED` 只能由人工重检改为 `CLEAR` 或按正式结果关闭/进入更新、失效、重新认证路径。

`merchant_qualification_certification_state_transition` 继续只使用 `EFFECTIVENESS`、`PROCESSING_PROGRESS` 两个正式维度；每条正式迁移只改变对应的一个正式维度，不增加任何主体依赖 gate 字段。`merchant_qualification_subject_gate_history` 是正式“因主体认证无效暂停适用”业务语义的主体依赖技术门禁追加历史，不是新业务状态、`currentEffectStatus`、`processKind/processStatus`、第三个 `state_dimension_code` 或第三个认证状态机。

`merchant_qualification_subject_gate_history` 至少包含：`history_id`、`qualification_certification_id`（FK 到 `merchant_qualification_certification`）、`gate_before_code`、`gate_after_code`、`subject_certification_id`/主体认证版本（FK 到 Slice 2 商户主体认证）、`trigger_code`/`reason_code`、`actor_account_id`/`source_code`、`occurred_at`、`request_id`、必要的 `certification_review_id`/重检引用。gate 值必须受闭集 `CLEAR`、`SUBJECT_INVALID_SUSPENDED`、`SUBJECT_RECHECK_REQUIRED` 约束；该表只追加、不覆盖，禁止声明 `state_dimension_code`。

`merchant_certification_review`（正式逻辑 `certification_review` 的商户物理部分）至少保存本次审核结论、审核理由、审核人、认证版本、补正范围、`rectification_due_at` 和 `rectification_closed_at`。当结论为 `CORRECTION_REQUIRED` 时，`rectification_due_at` 必须由平台认证审核员在当前任务中明确设置并满足时间合法性检查；其他结论不得伪造补正截止时点。不得设置统一 3 天、7 天等默认期限。

补正期限只控制人工处理窗口，不是新的认证业务状态。期限到达后不得由定时任务、数据库事件或其他系统自动写入 `REJECTED`/`INVALIDATED`；必须由平台认证审核员以明确、有理由的人工结论关闭本次处理。正常更新期间，补正期限到达或逾期本身不得使仍有正式依据的旧认证自动失效。

### 6.6 材料、结构化字段与文件

`merchant_certification_material`（正式逻辑 `certification_material` 的商户物理部分）必须采用类型化外键关系，禁止通用 `object_type + object_id` 作为业务完整性方案。每行必须且只能关联一个主体认证或资质认证；可用互斥检查/生成列加唯一约束实现。

材料字段至少包括：

- `merchant_material_id`、`material_ref`、认证外键、`mat_code`、材料版本；
- `applicability_code`：`REQUIRED`、`CONDITIONAL_REQUIRED`、`NOT_APPLICABLE`；
- `material_status_code` 作为材料技术/处理属性，不得替代认证业务状态；
- 提交者、提交时间、人工确认时间、`version`。

`mat_code` 只能来自 Slice 2 正式清单，数据库不得接受 `MAT-ACT`、`MAT-NC` 或未知代码。适用条件由 Service 按正式材料规则判定，不能由客户端声明覆盖。

`material_structured_field` 采用封闭 `field_code` 注册表，不做无限制 EAV 或任意 JSON 业务字段。至少支持以下最小字段族：

- `FS`：主体名称、统一标识摘要、法定代表人/经营者摘要、经营地址摘要、登记状态、代理关系/期限摘要；
- `VS`：最低身份核验结果、持有人/平台身份摘要、代理关系摘要；
- `FQ`：食品许可/备案摘要、其他许可/登记摘要、人工确认的最低资质摘要；
- `VQ`：登记卡/登记信息、地点/时间/辖区摘要、经营项目/禁限经营/当前效力摘要。

字段值必须最小化、脱敏或保存摘要/哈希；不得存储 `MAT-NC` 中的生物识别、家庭、财务、健康、全员证件、社会轨迹等内容。人工修正必须保留 AI 原候选、修正前后值、修正理由、修正人和时间。

`file_metadata` 和 `merchant_certification_material_file_link` 是 cross-cutting 文件支撑，复用 Slice 1 文件合同：对象只存私有对象存储，MySQL 存元数据和类型化关联，不存二进制，不产生公共 URL 或预签名 URL。Merchant Certification 只能经正式文件 Service/接口绑定逻辑材料，不能直接拥有或直接写入这两个横切表。技术生命周期字段只能表达对象绑定/可访问/处置，不构成业务认证状态。

Slice 2 文件关联的真实 FK 闭合为：`merchant_certification_material_file_link.file_metadata_id` → cross-cutting `file_metadata` 主键；`merchant_certification_material_file_link.merchant_material_id` → `merchant_certification_material` 主键。关联表必须显式建立这两个 FK、关联行唯一约束和删除/更新规则；不得使用 `object_type + object_id`，不得让同一 link 行同时 FK Slice 1 组织材料表和 Slice 2 商户材料表。Slice 1 的 `organizer_certification_material` 及其既有 objectRef 文件实现保持不动。

该 cross-cutting 商户物理 link 表至少包含 `merchant_material_file_link_id`、`merchant_material_id`、`file_metadata_id`、`created_at`、`version`；主键为 link 自身外部/内部标识，唯一约束为 `(merchant_material_id, file_metadata_id)`，两个 FK 均按 `RESTRICT`/显式 Service 解绑规则处理，不使用级联删除认证材料或文件事实。`file_metadata` 的对象引用唯一性继续由文件支撑表约束；文件 Service 只能接收已授权的商户材料引用并在事务内创建该 link。

### 6.7 AI 表

`ai_processing_task` 的正式辅助状态只使用：

`NOT_EXECUTED`、`RUNNING`、`EXTRACTION_SUCCEEDED`、`LOW_CONFIDENCE`、`FAILED`、`UNRECOGNIZED`、`CONFLICT`、`PENDING_MANUAL`、`CORRECTED`、`TRANSFERRED_TO_HUMAN`。

AI 状态与认证双维度状态并行，绝不能写入认证最终结论。任务必须关联具体认证版本和材料输入；输入为空、包含禁止材料或超出认证类型材料范围时拒绝创建。

`ai_assistance_result` 至少保存：提供方/适配器标识、非正式候选结果、置信度（可空）、不确定字段、冲突项、失败原因、`is_unverified=true`、是否非官方模拟、生成时间。不得保存可被误认为官方结论的字段，不得调用自由网页搜索作为事实来源。

### 6.8 索引与查询约束

至少建立以下索引，并根据实际执行计划确认列顺序：

- 商户账号、注册状态、商户类型组合索引；
- 认证 `(merchant_id, current_marker)` 唯一索引；
- 认证当前有效性、处理进度、更新时间索引；
- 审核/待办队列按处理状态、类型、创建时间索引；
- 材料按认证、材料代码、版本索引；
- AI 任务按认证、状态、创建时间索引；
- 状态转换、审查、补正按认证和时间追加查询索引；
- 资质主体依赖门禁按 `(subject_applicability_gate_code, subject_gate_changed_at)` 索引，主体认证版本和人工重检人/时间可追溯；
- 文件对象引用唯一索引、材料关联索引；
- 审计继续使用既有请求指纹、幂等和结果资源索引。

禁止为方便查询建立无范围的跨租户全文索引或万能资源搜索入口。所有列表均先做服务器侧授权范围，再做过滤、排序、分页和总数查询。

## 7. Flyway 前向迁移方案

后续 Codex 实现时按以下顺序执行：

1. 启动前核对正式迁移文件、`flyway_schema_history`、数据库连接和当前最新版本；
2. 只新增递增版本迁移；
3. 先建商户、`merchant_subject_certification`、`merchant_qualification_certification` 及其正式版本/`EFFECTIVENESS`/`PROCESSING_PROGRESS` 转换表；
4. 在两类商户认证当前表和主体表建立后，建立 Merchant Certification 拥有的 `merchant_qualification_subject_gate_history`，显式 FK 到资质和主体认证；该表不包含、不复用 `state_dimension_code`；
5. 再建 `merchant_certification_material`、`merchant_material_structured_field`；
6. 如正式横切 `file_metadata` 尚未物理化，由 cross-cutting 前向扩展先建立文件元数据表；随后建立 cross-cutting 物理表 `merchant_certification_material_file_link`，并显式建立 `file_metadata` 外键和 `merchant_certification_material` 外键；不得修改 Slice 1 组织材料物理表或让 link 同时 FK 两套材料表；
7. 再建 `merchant_certification_review`、补正处理所需审查事实、AI 任务/输入/结果表；不得为日常认证补正创建或写入 `correction_record`；
8. 补充资质主体依赖门禁字段、gate history 闭集/追加约束、正式转换表外键、`CHECK ENFORCED`、生成列、唯一约束和索引；不得向正式转换表增加 gate 字段；
9. 用种子/约束确保材料代码、商户类型和主体依赖门禁闭集只来自正式候选；
10. 迁移失败必须停在迁移层，不以手工改表或修改旧迁移绕过；
11. 迁移完成后使用真实 MySQL 验证结构、约束、唯一性、真实 FK、回滚恢复策略和旧 Slice 0/1 表兼容性。

本轮不创建或执行任何 SQL；不引入 MQ、分布式锁、Outbox、微服务或其他未经批准基础设施。

## 8. Controller 与 HTTP 职责

### 8.1 Controller 边界

Controller 只负责：鉴权入口、参数绑定、格式校验、调用 Service、映射 `Result<T>`、透传 `X-Request-Id` 和声明的 HTTP 响应。Controller 不得：

- 直接访问 Mapper；
- 开启事务；
- 判断认证状态转换；
- 依据客户端 `tenantId`、角色、状态或对象引用放行；
- 组装跨模块 SQL；
- 直接读写文件对象；
- 直接调用 AI 提供方；
- 直接写审计、待办或通知表。

### 8.2 正式 API 映射

本候选沿用 `API.md` 中 `API-CERT-001` 至 `API-CERT-008` 的正式操作，不另起一套资源命名：

| 操作 | HTTP | 调用者 | 业务职责 |
|---|---|---|---|
| `POST /merchants/registrations` | POST | `FOOD_MERCHANT` | 本人注册、类型和最低注册信息；注册与认证分离 |
| `POST /merchants/{merchantRef}/profile-correction-requests` | POST | `FOOD_MERCHANT` / 商户本人 | 本人注册信息补正请求；不直接改变认证/活动事实 |
| `POST /merchants/{merchantRef}/subject-certifications/submissions` | POST | 商户本人 | 按类型提交 `FS/VS` 正式材料 |
| `POST /merchants/{merchantRef}/qualification-certifications/submissions` | POST | 商户本人 | 主体当前有效后提交 `FQ/VQ` 材料 |
| `POST /certification-submissions/{submissionRef}/ai-tasks` | POST | 商户本人触发；审核人受控读取 | 创建 AI 辅助任务，失败转人工 |
| `GET /ai-tasks/{taskRef}` | GET | `PLATFORM_CERT_REVIEWER`（仅履职范围） | 读取受控 AI 内部状态和非正式结果；商户不读 AI 内部结果 |
| `POST /certification-submissions/{submissionRef}/reviews` | POST | `PLATFORM_CERT_REVIEWER` | 人工结论或补正结论 |
| `POST /certification-submissions/{submissionRef}/rectification-requests` | POST | `PLATFORM_CERT_REVIEWER` | 创建材料/字段补正要求 |
| `POST /ai-tasks/{taskRef}/assistance-corrections` | POST | 当前 Slice 2 仅平台认证审核人 | 保存人工修正，继续走认证模块用例 |

认证提交引用的 `submissionRef` 在实现中必须是对应主体/资质认证版本的受控外部引用，不得暴露数据库主键。文件上传、完成绑定、预览/下载、历史、通知、待办继续复用 `API-SUP-001` 至 `API-SUP-006` 的横切合同，不新增公共文件下载路径。

`API-CERT-002` 的 Controller/API 授权只允许 `FOOD_MERCHANT` 且 `merchantRef` 必须属于当前商户本人。`PLATFORM_ADMIN` 的重复身份、归属争议和类型核对不得复用该路径、不得代商户提交；本候选只保留内部治理 Service，不新增治理 HTTP endpoint。

正式 `API.md` 当前没有新增商户全量查询或公开审核队列路径。本候选不擅自添加此类公开资源；平台审核队列通过现有必须待办和模块内部 `CertificationCaseQuery` 供受控服务使用，商户/审核人资源历史通过既有历史操作读取。若后续产品确实需要新的公开列表路径，必须先单独更新正式 API 合同，不得由 Codex 在实现中自行增加。

### 8.3 写入请求与响应

所有写操作必须携带 `Idempotency-Key`，由服务端计算指纹并存入 MySQL。正常 JSON 响应使用：

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {}
}
```

失败响应仍使用 `Result<T>`，`data=null`，HTTP 状态与错误码首三位一致；成功、失败和文件响应均必须返回 `X-Request-Id`，不把 `requestId` 放入业务响应体，链路标识只通过 `X-Request-Id` 响应头、MDC 和审计关联。

## 9. Service 用例与事务边界

### 9.1 必须提供的业务用例

Service 层至少提供以下明确用例，不提供万能 `updateStatus` 或通用 CRUD：

- `registerMerchant`：注册账号归属、类型和最低信息校验；
- `requestProfileCorrection`：仅 `FOOD_MERCHANT` 对本人商户发起注册信息补正及原因记录；`PLATFORM_ADMIN` 的重复身份、归属争议、类型核对使用独立内部治理 Service，不通过 `API-CERT-002` 代商户提交；
- `submitSubjectCertification`：主体材料适用性、文件绑定、版本和首次/更新/重新认证门禁；
- `submitQualificationCertification`：主体当前有效门禁、持久化 `subject_applicability_gate_code=CLEAR`、FQ/VQ 分支材料、版本和处理类型；
- `requestCertificationRectification`：审核人按材料/字段提出补正，并在本次 `CORRECTION_REQUIRED` 审查事实中设置受控 `rectificationDueAt`；
- `decideCertification`：审核人执行补正、通过或不通过；按 `processKind` 计算当前效力，不把人工不通过无条件映射为 `REJECTED`；
- `createAiTask`：创建输入快照和辅助任务；
- `readAiTask`：仅向履职范围内的 `PLATFORM_CERT_REVIEWER` 返回受控任务/非正式结果；商户读取的是本人认证业务处理状态、补正要求和正式业务结果，不是 AI 内部任务；
- `correctAiAssistance`：人工修正并留痕，不直接生成认证结论；
- `suspendQualificationOnSubjectInvalidation`：主体认证失效时在同一事务内持久化资质依赖暂停门禁、追加转换历史、审计并创建重检/责任待办；
- `markQualificationRecheckRequiredOnSubjectRecovery`：主体重新 `APPROVED_VALID` 时只将既有暂停门禁转为 `SUBJECT_RECHECK_REQUIRED`，追加历史/审计并创建平台审核员人工重检待办，不清除门禁；
- `reviewQualificationAfterSubjectRecovery`：仅 `PLATFORM_CERT_REVIEWER` 按资质自身期限、主体关联、范围和当前处理进度人工重检，明确清除暂停、继续正常更新、进入自身非有效或重新认证等正式结果；
- `queryCertificationSummary`：面向受控后续模块返回最小当前摘要；
- `queryCertificationHistory`：按资源所有权和审核权限分页读取追加历史。

平台治理的注册重复/归属争议、类型核对和认证有效性治理必须使用单独的领域 Service 用例；不得把平台治理伪装成日常认证审核，也不得通过客户端状态直接改当前视图。`API-CERT-002` 不接受 `PLATFORM_ADMIN` 作为调用者，不新增治理 HTTP endpoint；治理 Service 只作为内部受控用例存在。

`requestCertificationRectification` 必须在同一事务内追加 `merchant_certification_review(CORRECTION_REQUIRED)`、补正范围、理由、审核人和 `rectification_due_at`，再追加 `PROCESSING_PROGRESS` 迁移、新材料版本入口，并创建带相同截止时点的必须待办。期限由平台认证责任域的审核员按当前任务设置；Service 不提供统一默认天数。到期只表示人工处理窗口已到，不触发自动不通过、自动失效或自动状态迁移；到期后的结束/不通过必须由平台认证审核员人工、明确、有理由地调用 `decideCertification`。

`decideCertification` 必须按 `processKind` 处理人工不通过：`FIRST` 才将本次当前效力置为 `REJECTED`；`NORMAL_UPDATE` 在旧认证依据仍成立时保持 `APPROVED_VALID`，仅关闭本次更新并追加人工不通过事实，在已确认旧认证过期/失效/撤销/实质变化时才按准确原因转为 `INVALIDATED`；`REAUTHENTICATION` 关闭本轮并保留进入前已有的 `NOT_SUBMITTED`、`REJECTED` 或 `INVALIDATED`，不得用本轮不通过无条件覆盖原非有效事实。正常更新补正逾期本身不能使仍有正式依据的旧认证失效。

主体依赖门禁的 Service 规则固定为：主体认证从有效变为非有效时，锁定该商户当前资质行；无论资质自身当前效力是 `APPROVED_VALID`、`REJECTED` 还是 `INVALIDATED`，都在同一事务中写入 `SUBJECT_INVALID_SUSPENDED`、主体版本、原因和时间，追加 `merchant_qualification_subject_gate_history`、审计和必要待办，保留资质历史且不覆盖资质自身效力，但后续资格判断立即拒绝。若资质自身 `currentEffectStatus` 未变化，禁止写入任何 `EFFECTIVENESS` transition。主体恢复为 `APPROVED_VALID` 时，锁定所有仍为该主体暂停的资质行，只写入 `SUBJECT_RECHECK_REQUIRED`、恢复主体版本和重检待办，并追加 gate history；不得写入 `CLEAR`，不得自动恢复，也不得在资质自身效力未变化时写 `EFFECTIVENESS` transition。

`reviewQualificationAfterSubjectRecovery` 必须由 `PLATFORM_CERT_REVIEWER` 在同一事务内锁定资质、主体和当前处理事实，核对资质自身期限、主体关联、适用范围及已有处理进度后形成明确结果：资质自身仍有效且无更新处理时只追加 gate history/人工审核/审计，写 `gate=CLEAR` 并保持 `APPROVED_VALID`，不得伪造 `APPROVED_VALID → APPROVED_VALID` 的 `EFFECTIVENESS` transition；已有正常更新时只在 `PROCESSING_PROGRESS` 真实变化时追加对应 transition，同时追加 gate history；确认已过期/失效/撤销/实质变化时追加 gate history，并另行追加真实 `APPROVED_VALID → INVALIDATED` 的 `EFFECTIVENESS` transition；需要重新认证时保持当前非有效事实，仅在正式 `processKind/processStatus` 真实变化时追加 `PROCESSING_PROGRESS` transition。人工重检结论、门禁前后值、理由、审核人、主体版本、资质版本、审计和必要待办必须一起提交；任何分支都不得由主体恢复事件自动完成。

### 9.2 同一事务内的事实

以下事实必须在同一 MySQL 事务中成功或一起回滚：

- 注册/认证当前视图变更；
- 版本或状态转换历史追加；
- 材料、结构化字段、文件绑定事实；
- 主体依赖门禁变化、主体版本指向和资质人工重检事实，包括只追加的 `merchant_qualification_subject_gate_history`；gate-only 变化不得伪装为 `EFFECTIVENESS` 或 `PROCESSING_PROGRESS` transition；
- 人工审查、日常补正或 AI 人工修正留痕；日常补正不写入正式 cross-cutting `correction_record`；
- 必须待办创建；
- 必须审计追加；
- 幂等成功结果元数据。

必须待办创建失败时，业务事实事务回滚并返回 `REQUIRED_TODO_UNAVAILABLE`。审计追加失败按既有安全合同处理，不得静默成功。

补正事务必须同时持久化 `rectification_due_at`、补正理由、处理迁移、材料版本和待办截止时点；禁止把截止时间只放在通知或缓存中。期限到达不启动自动拒绝事务；人工收口时必须追加人工结论和理由，并与当前视图、历史、审计和必要待办在同一事务内完成。

### 9.3 提交后动作

通知只允许通过 `PostCommitSupportService` 在事务提交后发送。补正通知/待办必须携带已保存的 `rectification_due_at`；通知不得自行计算或改变期限。通知发送失败不得回滚已提交认证事实，但必须记录失败并允许后续补偿。AI 提供方调用不得把 Redis 当队列或事实源；AI 失败状态由 Service 在 MySQL 记录后转人工。

## 10. Mapper、Entity、DTO/VO 和映射

### 10.1 Entity 边界

Entity 只对应本模块拥有的商户物理表及正式关系，至少包括：

`MerchantEntity`、`MerchantRegistrationHistoryEntity`、`SubjectCertificationEntity`、`QualificationCertificationEntity`、`SubjectCertificationStateTransitionEntity`、`QualificationCertificationStateTransitionEntity`、`MerchantQualificationSubjectGateHistoryEntity`、`CertificationMaterialEntity`、`MaterialStructuredFieldEntity`、`CertificationReviewEntity`、`AiProcessingTaskEntity`、`AiTaskInputEntity`、`AiAssistanceResultEntity`。

`FileMetadataEntity`、`CertificationMaterialFileLinkEntity` 不属于 Merchant Certification Entity/Mapper；它们如需物理化，由 cross-cutting 文件模块通过正式文件 Service/接口提供。正式 cross-cutting `correction_record` 也不属于日常认证补正 Entity/Mapper。

Entity 不把 `Result`、HTTP 请求对象、认证上下文或客户端角色声明混入持久化模型；不把任意 JSON 直接映射为可修改业务状态。

### 10.2 DTO / Query / VO

所有 DTO/VO 后缀必须大写，命名示例：

- `MerchantRegistrationRequestDTO`；
- `ProfileCorrectionRequestDTO`；
- `SubjectCertificationSubmissionRequestDTO`；
- `QualificationCertificationSubmissionRequestDTO`；
- `CertificationReviewRequestDTO`；
- `CertificationRectificationRequestDTO`；
- `AiTaskCreateRequestDTO`；
- `AiAssistanceCorrectionRequestDTO`；
- `CertificationRectificationRequestDTO` 必须包含审核人明确设置的 `rectificationDueAt` 和补正理由；服务端不得填充统一默认天数；
- `CertificationHistoryQuery`、`CertificationCaseQuery`；
- `MerchantRegistrationVO`、`CertificationCurrentVO`、`CertificationHistoryListVO`、`CertificationCaseListVO`、`AiTaskVO`、`CertificationSummaryVO`。

DTO 只接收客户端允许提交的字段。`merchantRef`、材料代码、商户类型、当前状态、认证版本、主体有效性、审核人身份、组织/租户范围均由 Service 根据服务器事实确认或派生。`rectificationDueAt` 只允许当前履职范围内的 `PLATFORM_CERT_REVIEWER` 在补正请求中明确设置，必须保存并传入必须待办；不得使用统一 3 天、7 天或其他隐含默认值。`AiTaskVO` 只映射给平台认证审核人；商户 VO 只返回本人认证业务处理状态、补正要求和正式业务结果，不返回 AI 内部状态、置信度、冲突、风险、provider 结果或模拟细节。其他 VO 只返回当前调用者最小可见字段，禁止回传数据库 Entity、文件对象地址、AI 原始提示词或未脱敏敏感材料。

### 10.3 Mapper 与 XML

Mapper 只负责本模块持久化和受控查询：

- 简单按主键、唯一键、状态和版本更新优先使用当前项目规范的 MyBatis-Plus/LambdaWrapper；
- 审核队列、历史分页、当前有效摘要、类型化材料互斥关联等复杂查询使用明确 Mapper 方法和必要 XML；日常补正只查询/追加 `merchant_certification_review`、处理迁移和新材料版本，不提供 `correction_record` Mapper；
- XML 必须显式列名，不得 `select *`，不得拼接客户端字段、排序或表名；
- 更新必须带 `version`/当前条件并检查影响行数；
- gate-only 变化使用 `MerchantQualificationSubjectGateHistoryMapper` 只追加 `merchant_qualification_subject_gate_history`；`QualificationCertificationStateTransitionMapper` 只写正式 `EFFECTIVENESS` 或 `PROCESSING_PROGRESS` 且每条只改变一个正式维度，不接收 gate 前后字段；
- 不提供跨租户万能查询、任意状态写入、通用对象表查询；
- 文件绑定只能调用 cross-cutting 文件 Service，由其完成 `merchant_certification_material_file_link` 的真实 FK 写入；Merchant Certification 不提供该 link 的 Entity/Mapper；
- 所有分页查询由 Service 先完成权限范围约束，再调用 PageHelper。

## 11. 查询、历史和分页合同

### 11.1 公共分页

所有列表查询使用：

- `pageNum`：默认 `1`，最小 `1`；
- `pageSize`：默认 `10`，最小 `1`，最大 `100`；
- PageHelper 在实际 Mapper 查询前启动；
- 返回业务 `XxxListVO`，包含 `records`、`total`、`pageNum`、`pageSize`、`pages`；
- 不使用 `Page`、`PageInfo`、`CommonPage`、游标或旧 `page[after]/page[size]` 合同；
- 非法旧游标参数必须按 `INVALID_QUERY` 拒绝，不静默兼容。

### 11.2 受控查询

认证历史、补正历史、AI 任务历史和待办/通知列表必须分别使用明确 Query 和 VO。内部 `CertificationCaseQuery` 仅允许平台认证审核服务在已确认的审核范围内调用；它不是面向任意角色的公开跨租户搜索 API。

`CertificationSummaryQuery` 必须包含业务目的和可选已授权市场上下文；调用方身份、活动范围和目的由服务器侧上下文提供。查询必须先授权、再过滤排序分页，返回最小摘要，不返回原件和 AI 细节。

摘要查询必须直接读取资质当前行的 `current_effect_status_code` 与持久化 `subject_applicability_gate_code`：只有资质自身为 `APPROVED_VALID` 且 gate 为 `CLEAR` 才返回可支撑后续资格的 `qualificationUsable=true`；主体失效暂停或主体恢复待重检均返回不可用，不得仅因运行时重新读到主体 `APPROVED_VALID` 就清除门禁。

## 12. 成功、异常和错误码合同

### 12.1 统一处理

业务异常只能抛出已注册 `BusinessException(ErrorCode)`；Controller 不捕获后改写为成功。统一由 `GlobalExceptionHandler` 输出 `Result`，不得向客户端暴露堆栈、SQL、对象存储地址、AI 提供方内部信息或其他租户存在性。

### 12.2 Slice 2 ErrorCategory 与真实 `ErrorCode` 注册表对齐

已只读核对当前真实 `ErrorCode` 注册表：`CONCURRENCY_CONFLICT(409001)`、`SCOPE_DENIED(403002)` 及其他现有码按语义一致性复用；下表中标记“候选新增”的名称和六位码当前并不存在，后续只能在用户正式批准本候选后集中登记，不得在本轮修改 Java 文件，也不得声称它们已存在。

| 正式错误语义 | 当前注册表事实 | Slice 2 唯一六位候选 | 适用的正式 API 操作/边界 |
|---|---|---|---|
| `MATERIAL_REQUIRED` | 不存在 | 候选新增 `422021` | `API-CERT-003/004` 缺少正式必需材料 |
| `FILE_SCOPE_DENIED` | 不存在 | 候选新增 `403004` | `API-CERT-003/004` 文件未绑定当前商户/认证范围 |
| `SUBJECT_CERT_NOT_EFFECTIVE` | 不存在 | 候选新增 `422022` | `API-CERT-004` 主体当前不是 `APPROVED_VALID`；不得使用 `ACTIVITY_NOT_ELIGIBLE` |
| `MATERIAL_INAPPLICABLE` | 不存在 | 候选新增 `422023` | `API-CERT-004` 材料与固定食品商户/食品摊贩类型或适用规则不符 |
| `AI_UNAVAILABLE` | 不存在 | 候选新增 `503005` | `API-CERT-005` AI 任务依赖不可用；认证主流程仍记录失败并转人工 |
| `INPUT_NOT_ALLOWED` | 不存在 | 候选新增 `422024` | `API-CERT-005/008` 输入包含禁止材料、超出认证范围或不允许修正 |
| `RESPONSIBILITY_DENIED` | 不存在；不得借用语义不同的 `REVIEWER_NOT_AUTHORIZED` | 候选新增 `422025` | `API-CERT-006` 当前账号不具备本次认证责任范围 |
| `CONCURRENCY_CONFLICT` | 已存在 `409001`，语义一致，直接复用 | `409001` | `API-CERT-003—006/008` 版本、状态或重复结论竞争 |
| `SUMMARY_NOT_AVAILABLE` | 不存在 | 候选新增 `422026` | `API-CERT-007` 受控摘要当前不可提供 |
| `SCOPE_DENIED` | 已存在 `403002`，语义一致，直接复用 | `403002` | `API-CERT-007/008` 目的、组织/市场或商户范围不满足 |
| `AI_CORRECTION_NOT_ALLOWED` | 不存在 | 候选新增 `422027` | `API-CERT-008` 当前 AI 结果/审核阶段不允许人工修正 |

其他共性错误继续使用当前已注册且语义一致的 `VALIDATION_FAILED(400001)`、`INVALID_QUERY(400002)`、认证错误、隐藏 404、`IDEMPOTENCY_KEY_CONFLICT(409002)`、认证案件门禁错误、`REQUIRED_TODO_UNAVAILABLE(503002)`、`MATERIAL_OBJECT_UNAVAILABLE(503003)` 和 `MATERIAL_ACCESS_AUDIT_UNAVAILABLE(503004)`。不得用 `ACTIVITY_NOT_ELIGIBLE` 表达 Slice 2 主体认证无效导致资质不能提交；不得为方便复用数字而借用不一致的旧错误语义。

错误消息只能描述当前调用者可知的最小事实。对其他商户、其他组织、其他活动和隐藏资源统一使用不泄露存在性的结果。

## 13. 授权、组织/租户/商户范围与默认拒绝

### 13.1 角色与操作

只使用既有五个角色：

| 既有角色 | Slice 2 允许范围 |
|---|---|
| `FOOD_MERCHANT` | 本人商户注册、本人资料补正、本人认证材料提交、触发本人认证材料 AI 辅助、本人历史和本人原件；不得读取 AI 内部任务/结果 |
| `PLATFORM_CERT_REVIEWER` | 平台主体/资质认证人工审查、补正、结论、AI 人工修正、按履职范围读取 AI 内部任务/结果、受控审核队列和必要原件 |
| `PLATFORM_ADMIN` | 注册重复/归属争议、类型核对、平台治理和必要审计；不得调用 `API-CERT-002` 代商户补正，也不得替代日常认证审核结论 |
| `ORGANIZER_ADMIN` | 不参与平台认证结论；后续活动正式授权后只能获得最小当前摘要 |
| `ORGANIZER_STAFF` | 不读取平台认证原件、AI 结果或跨商户认证历史；Slice 2 不授予额外能力 |

### 13.2 授权顺序

所有详情、列表、历史、文件、AI、通知、导出类操作按以下顺序执行：

1. 认证请求身份；
2. 从服务器事实解析角色和当前账号；
3. 解析资源外部引用并确认资源类型；
4. 查询 MySQL 中的商户归属、认证关系、当前角色、组织/市场范围和业务目的；
5. 先做范围校验，再做过滤、分页和数据读取；
6. 无权资源返回隐藏 404/最小错误；
7. 读取认证原件前先成功写入文件访问审计；
8. 只映射当前调用者有权看到的字段。

客户端传入的 `tenantId`、`merchantRef`、角色、`newStatus`、当前有效性、组织或市场引用只作为候选输入，不能作为授权事实。缓存不参与最终授权；Redis 不保存平台认证会话、当前状态或审计事实。

### 13.3 原件和最小披露

- 商户本人可读本人已绑定原件；
- `PLATFORM_CERT_REVIEWER` 仅在对应审核用例中读取原件；
- `PLATFORM_ADMIN` 仅在有明确治理目的、范围和审计时读取必要材料；
- `ORGANIZER_ADMIN`、`ORGANIZER_STAFF` 不读取认证原件；
- `FOOD_MERCHANT` 不读取 `GET /ai-tasks/{taskRef}` 的 AI 内部状态、置信度、冲突、风险、provider 结果或内部模拟结果；商户只获得本人认证业务处理状态、补正要求和正式业务结果；
- Slice 2 不向未来活动审核责任人开放 AI 内部读取或修正能力；
- 后续活动调用只得最小当前摘要；
- 访客不获得平台认证事实、材料、AI 或商户身份信息。

## 14. 审计、待办和通知

每个改变业务事实或访问敏感原件的用例必须形成审计事实，至少包含既有 `AuditEvent` 所需的：事件键、操作者类型/账号/角色、商户/组织/市场上下文、动作、目标资源、结果、理由、`request_id`、幂等范围/键哈希、请求指纹和结果资源引用。

必须审计的事件至少包括：

- 注册提交、注册补正、重复/归属争议、类型核对和注册结论；
- 主体/资质提交、补正要求、补正提交、人工通过/不通过；
- 过期、撤销、重大变更导致的当前有效性失效；
- 主体失效导致资质 `SUBJECT_INVALID_SUSPENDED`、主体恢复导致 `SUBJECT_RECHECK_REQUIRED`、平台认证审核员人工重检和最终门禁/效力结果；
- AI 任务创建、成功、失败、低置信度、冲突、转人工、人工修正；
- 原件预览/下载、文件绑定、文件处置；
- 摘要查询的受控调用结果（不记录原文内容）。

认证处理产生的当前责任待办必须通过 `TodoService.createRequired` 与业务事实同事务创建；待办失败回滚。通知只在事务提交后调度，通知失败不得回滚事实，但必须留下可追踪失败记录。不得把 AI 结果、原始材料全文、秘密或其他租户信息写入通知和审计消息。

补正待办必须携带与 `merchant_certification_review.rectification_due_at` 相同的截止时点；通知只传递该已保存期限和最小补正信息，不自行计算期限、不自动改变认证状态。期限到达后仍需平台认证审核员人工、有理由收口。

## 15. 文件元数据、对象存储、授权和生命周期

Slice 2 正式涉及文件，必须遵守已冻结文件合同：

- 对象存储为私有 MinIO/S3-Compatible；
- `objectRef` 为不透明 `obj_[0-9a-f]{32}`，不得生成公共 URL、物理路径或预签名 URL 返回前端；
- 允许 `application/pdf`、`image/jpeg`、`image/png`；单对象 1 至 10 MiB；
- 同时校验请求 MIME、文件魔数、实际长度和 SHA-256；
- 文件先进入未绑定技术状态，只有在认证事务内完成类型化材料关联后才成为业务事实；
- 认证失败后的未绑定对象只能按既有安全流程尽力清理，不能产生悬空业务关联；
- 读取前先完成服务器授权和成功审计；
- 文件响应可为原始字节/明确 `Content-Type`，但仍必须返回 `X-Request-Id` 并执行访问审计；
- 不引入杀毒服务、MQ、异步文件事实或第二持久化源；
- 处置只处理未绑定或按正式数据生命周期允许的对象，不删除认证历史事实。

材料文件关联必须通过 cross-cutting 文件 Service 绑定具体 `merchant_certification_material`，并由 `merchant_certification_material_file_link.merchant_material_id` 真实 FK 指向该表；不允许一个无类型文件引用被任意认证或任意租户复用，也不允许 link 同时指向 Slice 1 组织材料物理表。

## 16. AI 辅助、人工最终判断和失败降级

### 16.1 AI 适用范围

AI 只可辅助：

- OCR/文本或结构提取；
- 字段规范化和材料间比较；
- 置信度、冲突和风险提示；
- 非官方模拟结果展示。

AI 不得：

- 直接写 `APPROVED_VALID`、`REJECTED` 或人工结论；
- 直接改变注册/认证正式状态；
- 访问 `MAT-NC`；
- 通过自由网页搜索补充事实；
- 将非官方模拟结果包装为官方证明；
- 代替平台认证审核人。

### 16.2 适配器和降级

Service 只依赖本地 `AiAssistancePort`/等价端口，AI 提供方、模型、地域和具体部署不在本候选中确定。适配器只接收认证版本允许的材料输入，返回带来源、置信度、未核验标记和失败原因的结构化结果；不得让 AI 适配器直接写业务 Mapper。

以下情况必须落库并进入人工路径：超时、不可用、解析失败、低置信度、未识别、字段冲突、来源不明。主认证流程不得因 AI 失败而丢失草稿、伪造提交或阻断人工审查。人工修正必须保留原始 AI 候选，最终结论仍只由受权人工 Service 用例产生。

## 17. 幂等、并发和重复提交

### 17.1 幂等

所有写操作都必须：

1. 要求 `Idempotency-Key`；
2. 按账号、商户、业务动作、资源范围构造 `idempotency_scope`；
3. 对规范化请求语义计算小写 64 位十六进制 SHA-256 `request_fingerprint`；
4. 不保存原始 JSON 作为指纹；
5. 在 MySQL 审计幂等元数据中保留 7 天；
6. 同一 scope/key 且指纹相同，重放原成功结果并返回 `Idempotency-Replayed: true`；
7. 同一 scope/key 但语义不同，返回 `IDEMPOTENCY_KEY_CONFLICT(409002)`；
8. 业务失败不能伪造成功重放结果。

### 17.2 并发

- 当前商户、认证版本和文件绑定使用数据库唯一约束；
- 当前视图更新使用 `version` 或条件更新并检查影响行数；
- 同一认证已有处理中案件时返回 `CERTIFICATION_CASE_ALREADY_IN_REVIEW`；
- 同一对象重复绑定、材料版本冲突和审核人重复结论必须由数据库约束与 Service 双重阻断；
- 不引入 Redis 锁、分布式锁或 MQ；
- 事务隔离、锁定读取和索引必须通过真实 MySQL 集成测试验证。

## 18. OpenAPI 3.1 实施合同

### 18.1 基础合同

后续实现对应的 OpenAPI 3.1 文档必须：

- 声明 `openapi: 3.1.x`、服务标题和版本；
- 合并 Slice 0、Slice 1 已冻结路径与 Slice 2 认证路径；
- 每个 operation 使用唯一 `operationId`；
- `$ref` 全部可解析，不使用未定义的通用分页/错误模型；
- Bearer 认证只作为身份入口，授权仍由服务器 MySQL 事实完成；
- JSON 响应统一引用 `ResultXxx`，文件字节响应按正式例外合同声明；
- 所有成功、失败和文件响应声明 `X-Request-Id`，写操作声明必填 `Idempotency-Key`；
- 不在成功/失败业务 body 中加入 `requestId`；
- 外部引用字段使用不透明字符串格式，不暴露数据库主键；
- 日期时间使用项目 Java `java.time` 对应的 `date-time`，不把时区/格式交给客户端任意解释；
- 明确 400、401、403、404、409、422、503 等错误响应均为 `Result<null>`。

### 18.2 组件模型

必须定义并复用以下模型，名称保持大写后缀：

`MerchantRegistrationRequestDTO`、`MerchantRegistrationVO`、`ProfileCorrectionRequestDTO`、`CertificationSubmissionRequestDTO`、`CertificationReviewRequestDTO`、`CertificationRectificationRequestDTO`、`AiTaskCreateRequestDTO`、`AiTaskVO`、`AiAssistanceCorrectionRequestDTO`、`CertificationCurrentVO`、`CertificationHistoryListVO`、`CertificationSummaryVO`、`ResultMerchantRegistrationVO`、`ResultCertificationCurrentVO`、`ResultAiTaskVO`、`ResultCertificationHistoryListVO`、`ErrorResult`。其中 `AiTaskVO/ResultAiTaskVO` 的安全可见范围仅为履职范围内的 `PLATFORM_CERT_REVIEWER`；商户不得通过任何 VO 读取 AI 内部字段。

枚举必须固定为本文件及正式文件列出的闭集：商户类型、注册状态、认证当前有效性、处理类型、处理进度、人工结论、AI 状态、材料代码、材料适用性。`CertificationRectificationRequestDTO.rectificationDueAt` 为审核人必填的 `date-time` 字段，不设 3 天/7 天默认值；响应可回显受控截止时点。`REJECTED` 是本次人工处理结论，`currentEffectStatus` 必须按 `processKind` 和旧认证事实派生。OpenAPI 不得把这些枚举声明为任意字符串。

`CertificationCurrentVO`、`CertificationSummaryVO` 只增加最小只读结果：`qualificationUsable` 和 `qualificationApplicabilityGate`。后者闭集为 `CLEAR`、`SUBJECT_INVALID_SUSPENDED`、`SUBJECT_RECHECK_REQUIRED`，只表达正式“因主体认证无效暂停适用”的持久化技术映射；不是新增业务状态、`currentEffectStatus` 或 `processKind`。只有 `qualificationCurrentEffect=APPROVED_VALID` 且 gate 为 `CLEAR` 时 `qualificationUsable=true`。`API-CERT-002` 的 OpenAPI security 只声明 `FOOD_MERCHANT`/本人资源，不能声明 `PLATFORM_ADMIN` 或其他治理参与者；主体恢复后的人工重检继续是内部 Service 用例，不新增 HTTP endpoint。

### 18.3 公开列表和资源暴露边界

OpenAPI 不得新增任意商户搜索、跨租户审核队列、认证原件导出或 AI 全量结果接口。历史、待办、通知使用既有 `pageNum/pageSize` 合同；内部 `CertificationCaseQuery` 和 `CertificationSummaryQuery` 不作为公共路径发布。若正式 API 基线后续批准新增路径，必须先由 Chat/用户完成正式 API 变更，再进入 Codex 实现。

## 19. 测试和验证合同

本候选不宣称任何测试已执行。后续 Codex 实现必须至少覆盖以下层级。

### 19.1 单元测试

- 商户类型和材料闭集校验；
- 注册与认证分离；
- 主体有效门禁；
- 正常更新保留旧当前有效、重新认证使当前不可用；
- `FIRST`、`NORMAL_UPDATE`、`REAUTHENTICATION` 人工不通过分别保持本候选规定的当前效力语义；
- 过期/撤销/重大变更统一映射 `INVALIDATED`；
- 补正截止时点由审核人明确设置，无统一默认天数，逾期不自动拒绝且必须人工、有理由收口；
- 资质主体失效派生阻断且不自动恢复；
- AI 状态与认证状态隔离；
- AI 失败转人工；
- 日常认证补正只追加 `merchant_certification_review(CORRECTION_REQUIRED)`、处理迁移和新材料版本，不写入正式 cross-cutting `correction_record`；历史原事实错误才进入受控更正路径；
- DTO 到领域命令和 VO 最小映射；
- 幂等指纹、重复语义和不同语义冲突；
- 默认拒绝、隐藏 404 和敏感字段脱敏。

### 19.2 Service 测试

- `FR-MER-REG-01—04` 全路径及重复/归属争议；
- `FR-MER-CERT-01—06` 首次、补正、正常更新、重新认证、失效和最小摘要；
- `FR-MER-QUAL-01—06` FS/FQ/VS/VQ 适用分支和主体门禁；
- 主体有效且资质有效、主体失效后资质进入持久化暂停、主体恢复后仍不可直接使用、人工重检恢复、人工重检发现资质自身失效/需重新认证，以及历史/审计不覆盖；
- 人工重检确认资质自身仍有效时才清除 gate 并恢复可用；确认已过期/实质变化时进入 `INVALIDATED`，确认需重新认证时进入既有 `REAUTHENTICATION` 处理；
- A：`APPROVED_VALID+CLEAR` 在主体失效后变为 `APPROVED_VALID+SUBJECT_INVALID_SUSPENDED`，只追加 gate history，不产生虚假的 `APPROVED_VALID→APPROVED_VALID` `EFFECTIVENESS` transition；
- B：主体恢复只变为 `SUBJECT_RECHECK_REQUIRED`，资质自身效力未变化时只有 gate history，无 `EFFECTIVENESS` transition；
- C：人工重检确认仍有效时变为 `CLEAR+APPROVED_VALID`，只有 gate history、人工审核和审计事实，无虚假 `EFFECTIVENESS` transition；
- D：人工重检确认资质已失效时同时追加 gate history 和真实 `APPROVED_VALID→INVALIDATED` `EFFECTIVENESS` transition；若 `processKind/processStatus` 变化，另按正式维度追加 `PROCESSING_PROGRESS` transition；
- `FR-AI-01—05` 提取、置信度/冲突、修正、非官方模拟、失败降级；
- 平台审核人、平台管理员、商户本人、组织管理员、组织员工的正负权限；商户触发 AI 后不能读取 AI 内部结果，平台认证审核员可按履职范围读取；
- 补正期限保存、必须待办截止时点、逾期不自动拒绝、人工收口及正常更新旧认证继续有效；
- `MATERIAL_REQUIRED`、`FILE_SCOPE_DENIED`、`SUBJECT_CERT_NOT_EFFECTIVE`、`MATERIAL_INAPPLICABLE`、`AI_UNAVAILABLE`、`INPUT_NOT_ALLOWED`、`RESPONSIBILITY_DENIED`、`SUMMARY_NOT_AVAILABLE`、`SCOPE_DENIED`、`AI_CORRECTION_NOT_ALLOWED` 与 `CONCURRENCY_CONFLICT` 的集中错误码映射；
- 必须待办同事务、通知提交后；
- 审计失败、对象存储失败、AI 失败的回滚/降级语义；
- 同一认证重复提交、重复补正、重复结论和版本竞争。

### 19.3 Mapper/数据库集成测试

必须使用真实 MySQL 和实际 Flyway 迁移验证：

- V1 至当前新增迁移顺序及旧表兼容；
- 外键、`CHECK ENFORCED`、生成列、唯一性和当前版本唯一约束；
- 认证状态历史追加且当前视图不覆盖历史；
- 材料互斥外键和材料代码闭集；
- 文件对象引用唯一、材料关联范围和版本竞争；
- `rectification_due_at` 在 `CORRECTION_REQUIRED` 时必填、随审查事实/待办同事务保存，逾期不产生自动拒绝；
- 日常补正不会写入 cross-cutting `correction_record`，文件元数据/link 仍由 cross-cutting 所有并经正式文件 Service 调用；`merchant_certification_material_file_link` 的两个真实 FK 分别指向 `file_metadata` 和 `merchant_certification_material`，不得产生孤儿关联；
- E：真实 MySQL 验证 `merchant_qualification_subject_gate_history` 的资质/主体 FK、gate 闭集、只追加性、并发唯一/版本条件、事务回滚和审计一致性；验证 gate-only 变化不产生正式 `EFFECTIVENESS`/`PROCESSING_PROGRESS` transition，并验证 Slice 1 组织材料表和既有 objectRef 链路未被迁移；
- PageHelper 分页、排序稳定性和范围先行；
- 并发更新影响行数、死锁/锁等待处理和重试边界；
- 事务回滚时不存在半条认证事实、半条状态历史或半条必须待办。

### 19.4 Controller/API 测试

- `Result<T>` 外层结构、HTTP 状态、错误码和 `X-Request-Id`；
- `Idempotency-Key` 缺失、重放和冲突；
- DTO 校验、枚举闭集和禁止客户端状态覆盖；
- OpenAPI 3.1 operationId、Schema、引用、请求/响应示例和错误映射；
- 资源不存在/无权时不泄露跨商户信息；
- `API-CERT-002` 仅允许 `FOOD_MERCHANT`/本人，`PLATFORM_ADMIN` 通过内部治理 Service 不得代商户调用，且没有新增治理 HTTP endpoint；
- `qualificationUsable` 仅在资质自身有效且主体依赖 gate 为 `CLEAR` 时为真，主体恢复后仍为不可用直至人工重检；
- 文件响应无公共 URL、无未审计读取；
- 所有成功、失败和文件响应均带 `X-Request-Id`；
- 认证提交、人工结论和 AI 人工修正只由正确角色访问；商户不能读取 AI 内部结果，平台认证审核员可按范围读取。

### 19.5 必要安全负向测试

至少验证：

- 商户 A 读取/提交商户 B；
- 商户触发本人 AI 后读取 `GET /ai-tasks/{taskRef}` 或伪造 AI 内部查询；平台认证审核员在无履职范围时读取；
- 组织管理员或员工读取平台认证原件；
- 平台管理员伪造日常认证审核人；
- 客户端传入其他 `tenantId`、角色、当前状态、主体有效性或组织/市场引用；
- 通过缓存、旧 JWT 声明或未授权对象引用绕过 MySQL 范围判断；
- 通过未绑定对象引用读取文件；
- 通过 AI 结果直接制造通过结论；
- 发送 `MAT-NC`、`MAT-ACT` 或未知材料代码；
- 使用旧游标、超大 `pageSize`、无范围列表和跨租户搜索；
- 重复提交、并发结论、重复绑定和幂等键语义冲突。

需要真实对象存储验证时，必须使用真实 MinIO/S3-Compatible 环境；Mock、HTTP 成功或仅端口可用不等同于文件集成通过。默认 Surefire 未覆盖的 `*IT` 必须显式纳入验证命令，不得用“构建成功”代替集成测试证据。

## 20. Slice 2 后端退出门禁

本节所列门禁已经过 Chat 独立审查并以 A 通过；设计已正式批准、正式冻结，并授权 Codex 进行 Slice 2 后端实现：

1. 需求覆盖：`MER-REG`、`MER-CERT`、`MER-QUAL`、`AI` 全部正式编号均有实现/测试映射；
2. 范围隔离：无 `APP`、`REVIEW`、`VENDOR`、`DECISION`、活动材料或 Slice 3 业务代码；
3. 状态正确：不新增业务状态，当前有效性、处理进度与持久化主体依赖门禁分离；主体恢复不自动恢复资质；gate-only 变化只写独立 gate history，不伪造 `EFFECTIVENESS`/`PROCESSING_PROGRESS` transition；当前视图与历史事实一致；
4. 角色正确：不新增角色，不把逐场责任指定变成角色，平台管理员不替代日常认证审核；
5. 数据正确：MySQL 是唯一业务事实源，资质主体依赖门禁、真实文件 FK、历史追加、唯一性、检查约束和并发条件真实生效；
6. 迁移正确：只追加 Flyway，旧迁移未改，真实数据库可从当前基线升级；
7. API 正确：`Result<T>`、错误码、`X-Request-Id`、幂等、分页、OpenAPI 3.1 一致；
8. 授权正确：默认拒绝、范围先行、最小披露、原件读取先审计，客户端声明/缓存不作为事实；
9. AI 正确：仅辅助，人工最终判断，失败可人工继续，非官方模拟显著标记且可追溯；
10. 事务正确：业务事实、历史、审计和必须待办同事务，通知提交后；
11. 文件正确：私有对象、元数据、类型化关联、MIME/魔数/大小/SHA-256、无公共 URL；
12. 测试正确：单元、Service、真实 MySQL/Flyway、必要真实对象存储、Controller/API 和安全负向测试均有可复核证据；
13. 工程正确：Controller 薄、无直接 Mapper、无 Controller 事务、Service 负责规则和事务、Mapper 负责持久化；
14. 交付正确：Chat 独立审查结论为 A、用户正式批准/冻结后，才允许进入 Codex 后端实现。

## 21. 正式批准与冻结结论

- 正式 Slice 2 范围：已按 `MER-REG`、`MER-CERT`、`MER-QUAL`、`AI` 及横切 `NOTICE/AUDIT/TENANT` 固定；
- Slice 3 隔离：已明确排除 `APP/REVIEW/VENDOR/DECISION` 及活动材料；
- 冻结工程规范：已继承 `Result<T>`、统一异常、请求链路、分页、Java/API、事务、Mapper、MySQL/Redis 边界；
- 状态：未新增正式业务状态，认证当前有效性与处理进度分离，并按 `FIRST/NORMAL_UPDATE/REAUTHENTICATION` 闭合人工不通过语义；
- 资质主体依赖：已持久化 `SUBJECT_INVALID_SUSPENDED`/`SUBJECT_RECHECK_REQUIRED` 技术门禁，主体恢复只产生人工重检路径，资质自身效力与主体暂停事实可区分；gate-only 追加历史使用 `merchant_qualification_subject_gate_history`，不写假 `EFFECTIVENESS`/`PROCESSING_PROGRESS` transition；
- 数据库：已区分统一正式逻辑实体与 S1 组织/S2 商户物理映射，只提出商户侧 V5 前向迁移候选，未创建 SQL，未修改 V1-V4；
- 补正：日常补正使用商户 `certification_review`、处理迁移和新材料版本，正式 cross-cutting `correction_record` 保留原事实错误受控更正语义；
- 文件/AI：文件元数据/link 归 cross-cutting 所有，Merchant Certification 经正式文件 Service 使用；商户不得读取 AI 内部结果，平台认证审核员按范围读取；
- 文件 FK：Slice 2 `merchant_certification_material_file_link` 明确 FK 到 `file_metadata` 和 `merchant_certification_material`，不触碰 Slice 1 组织材料文件链路；
- 期限/错误：补正截止时点、人工逾期收口、正式 ErrorCategory 候选码和 `X-Request-Id` 已同步；
- API：`API-CERT-002` 仅允许 `FOOD_MERCHANT`/本人，平台治理保持内部 Service；未擅自增加治理 HTTP endpoint、公开商户全量查询、跨租户审核队列或原件导出路径；
- 产物：本文件为已批准、已冻结的 Slice 2 实施设计；本次仅落盘治理状态与格式。
- 审批：Chat 已完成独立审查并以 A 通过；设计已正式批准、正式冻结，并授权后端实施。

窗口自检状态：

`OPEN_DECISIONS=NONE`
`OWNED_DEFECT=0`
`CONTRACT_DEVIATION=NONE`
`BLOCKERS=NONE`

正式批准状态：

`DESIGN_APPROVAL=GRANTED`
`DESIGN_FREEZE=YES`
`BACKEND_IMPLEMENTATION_AUTHORIZED=YES`
`CHAT_INDEPENDENT_REVIEW=A`
`APPROVAL_DATE=2026-08-20`

## 22. Chat 独立审查范围与正式结论

Chat 独立审查应重点核对：

1. `FR-MER-REG-01—04`、`FR-MER-CERT-01—06`、`FR-MER-QUAL-01—06`、`FR-AI-01—05` 是否逐项覆盖；
2. `MAT-FS/FQ/VS/VQ` 适用性和 `MAT-NC/MAT-ACT` 排除是否准确；
3. 双维度认证状态是否与正式状态基线一致，是否错误引入了新状态；
4. 认证当前视图、版本历史、状态转换、审计、待办和通知事务关系是否可实现；
5. 公开 API 边界是否仍与正式 `API.md` 一致，内部查询是否越过 Slice 3；
6. 平台审核人、平台管理员、商户、组织管理员/员工的默认拒绝和最小披露是否完整；
7. 文件对象、AI 辅助、人工最终判断、幂等、并发和真实验证门禁是否足以直接交给 Codex 实现。

以上核对项已由 Chat 完成独立审查，结论为 A；不存在 OPEN_DECISIONS、OWNED_DEFECT、CONTRACT_DEVIATION 或 BLOCKERS。

**正式结论：`CHAT_INDEPENDENT_REVIEW=A`；`DESIGN_APPROVAL=GRANTED`；`DESIGN_FREEZE=YES`；`BACKEND_IMPLEMENTATION_AUTHORIZED=YES`。**
