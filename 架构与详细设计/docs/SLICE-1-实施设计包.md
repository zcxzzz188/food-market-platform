# Stage 4 / Slice 1 实施设计包

`DOCUMENT_VERSION`: `1.0`
`DOCUMENT_STATUS`: `FORMALLY_APPROVED`
`CHAT_INDEPENDENT_REVIEW`: `A`
`DESIGN_APPROVAL`: `PASS`
`DESIGN_FREEZE`: `PASS`
`FORMAL_APPROVAL_DATE`: `2026-08-18`
`HISTORICAL_FORMAL_APPROVAL_DATE`: `2026-08-16` (original Slice 1 baseline)
`CURRENT_REVISION_STATUS`: `FORMALLY_APPROVED_AND_FROZEN`
`PURPOSE`: 在不改变 Slice 0 冻结合同、不进入 Slice 2 的前提下，定义主办组织主体认证、食品市集现实生命周期和活动期公开基础的可实现候选设计。
`DESIGN_PHASE_TEST_EXECUTION`: `NOT_RUN`
`HISTORICAL_BACKEND_IMPLEMENTATION_AUTHORIZED`: `YES` (2026-08-16 baseline)
`BACKEND_IMPLEMENTATION_AUTHORIZED`: `YES`
`FRONTEND_IMPLEMENTATION_AUTHORIZED`: `NO`
`SLICE_2_AUTHORIZED`: `NO`
`SCOPE_GATE`: `Stage 4 / Slice 1 only`

`OLD_FORMAL_BASELINE`: `2026-08-18 FORMALLY_APPROVED_AND_FROZEN`（历史批准与冻结记录保留）
`CHANGE_ID`: `NEW_CHANGE_CANDIDATE:JAVA_STYLE_AND_UNIFIED_API_CONTRACT_2026-08-19`
`CURRENT_CHANGE_STATUS`: `FORMALLY_APPROVED_AND_FROZEN`
`CURRENT_CHANGE_SCOPE`: 仅同步统一 `Result<T>`、响应头 `X-Request-Id`、`pageNum/pageSize` 分页和后续 OpenAPI 更新要求
`CURRENT_CHANGE_CHAT_INDEPENDENT_REVIEW`: `A`
`CURRENT_CHANGE_APPROVAL`: `PASS`
`CURRENT_CHANGE_FREEZE`: `PASS`
`CURRENT_CHANGE_FORMAL_APPROVAL_DATE`: `2026-08-19`
`CURRENT_CHANGE_PROJECT_OWNER_APPROVAL`: `PASS`
`OPENAPI_IMPLEMENTATION_CHANGED`: `NO`
`OPENAPI_FUTURE_SYNC_REQUIRED`: `YES`

以上 2026-08-19 变更已正式批准并冻结，不撤销或覆盖 2026-08-18 的旧正式批准历史，也不改变 Slice 1 业务、安全、租户、数据库、事务、状态机、公开字段、前端/Slice 2 未授权和既有后端实施授权边界。本文件旧 OpenAPI YAML 作为 `OLD_FORMAL_BASELINE` 历史证据原样保留；后续必须据新正式合同同步并重新校验实际 OpenAPI，旧 YAML 不得继续作为新合同实现依据。

## Normative Language

本文中的 `MUST`、`MUST NOT`、`REQUIRED`、`SHOULD`、`SHOULD NOT`、`RECOMMENDED`、`MAY` 和 `OPTIONAL` 按 RFC 2119 解释。

`Implementation-defined` 表示本文不指定唯一机制，但实现方 MUST 记录所选机制。核心正确性、持久性、幂等性、权限隔离、租户隔离、审计和公开边界不是 `implementation-defined`，只能按本文的 MUST 实现。

本文的 1.0 基线已于 2026-08-16 经 Chat 独立审查 A 并正式批准、冻结；该批准事实保留为历史基线。当前文件包含的两个合同缺口定向修订已于 2026-08-18 经 Chat 独立审查 A、设计批准 PASS、设计冻结 PASS，当前版本正式有效并授权 Slice 1 后端实施；前端实现和 Slice 2 仍未授权。

## 0. 输入门禁、正式范围与不可越界项

### 0.1 正式依据与权威顺序

本包只以本任务指定的正式文件及已冻结 Slice 0 设计包为依据。业务事实、角色、流程、状态、MAT 适用性和公开边界遵循以下顺序：

1. 用户当前明确批准的 Slice 1 边界和 Slice 0 冻结合同。
2. `REQUIREMENTS.md` 的总范围和模块切片。
3. `02-业务规则与审核边界.md` 的责任域、认证/审核/公开/租户原则。
4. `02A-材料清单与适用规则.md` 的材料唯一规则；本文不复制或改写 46 项 MAT。
5. `03-端到端业务流程.md` 的 F01、F15、F16 及与 Slice 1 交接有关的流程。
6. `04-业务状态与异常规则.md` 的对象状态、转换、暂停、恢复、历史和跨对象联动。
7. `05-功能模块与MVP需求.md` 的 FR-ORG-01—06、FR-MARKET-01—05 及模块边界。
8. `06-MVP优先级与实施切片.md` 的 Slice 0—5 切片顺序。
9. `ARCHITECTURE.md`、`DATABASE.md`、`API.md`、`SECURITY.md` 的正式技术基线。
10. `SLICE-0-实施设计包.md` 的已冻结实施合同；与本候选包冲突时，Slice 0 优先，本包必须停止并回报。

正式文件没有定义的业务事实，本文不予补造。本文提出的表名、字段名、OpenAPI 名称、错误码和内部事件名属于候选技术映射，不得被解释为新增角色、状态、流程、FR、MAT 或审批层级。

### 0.2 已批准的 Slice 1 边界

| 范围 | 本包处理方式 |
|---|---|
| ORG | `FR-ORG-01—06`；主办组织首次认证、补正、平台人工结论、正常更新、失效治理、重新认证和查询/治理视图。 |
| 材料 | 仅承接 `MAT-ORG-001—003` 的适用、提交、补正、形成、确认、可见性、留存和审计边界；材料对象使用正式架构的 MinIO/S3 Compatible 私有对象存储，MySQL 只保存对象元数据和业务关联；不自行解释材料名称、法规效力或新增材料。 |
| MARKET | `FR-MARKET-01—05`；市集创建、申请开放/停止、待开始、开始、事实结束、取消、终止及必要的申请条件配置。 |
| PUBLIC | Slice 1 所需的活动期市集公开/公共浏览基础；不实现 Slice 5 的完整公开收缩、商户/摊位公开闭环和归档公开。 |
| Slice 0 接入 | 复用已冻结 IAM、ORG-STAFF、TENANT、NOTICE、TODO、AUDIT、JWT/Refresh/CSRF、Scope、404 隐藏、成员、活动授权、责任指定和幂等合同。 |
| 明确排除 | Slice 2 商户注册、商户主体/资质认证、AI；Slice 3 活动申请/复核/专项确认/参加决定；Slice 4 摊位/签到/巡查/整改；Slice 5 完成/归档/公开收缩。 |

### 0.3 Slice 0 不可修改项

- `organizer` 和 `food_market` 是正式范围锚点；本包只能通过新的 Flyway 前向迁移显式扩展，MUST NOT 修改既有迁移。
- MUST NOT 新建同义 `organization`、`tenant`、`market` 父表，也 MUST NOT 用客户端传入的 `tenantId`、角色、组织或活动声明替代 MySQL 锚点解析。
- MUST NOT 修改冻结的 `/api/v1` 前缀、JWT Access/Refresh、RS256、`kid`、Access 15 分钟、Refresh family 7 天绝对期限、Strict Cookie、签名 double-submit CSRF、Scope、404 隐藏、五个系统角色和活动责任人语义。
- MUST NOT 把 Redis 用作正式事实、会话、审计、限流或幂等事实源；Slice 1 的正式事实和幂等仍由 MySQL 承载。
- MUST NOT 增加系统角色。活动审核责任人继续是既有角色在具体活动中的责任指定，不是 `ACTIVITY_REVIEWER` 等新角色。
- 关键业务事实、事务内审计和必要 `todo_item` MUST 同事务提交；提交后通知失败 MUST NOT 回滚已提交业务事实；关键待办写入失败 MUST 回滚该业务事务。

## 1. 问题陈述

Slice 1 是一个受 Slice 0 身份、组织成员、活动授权和租户隔离约束的业务增量：它让已具备主办组织锚点的业务责任域完成主办组织主体认证，并在组织认证当前有效时建立可管理的食品市集现实生命周期和活动期最小公开结果。

它解决以下问题：

1. 组织首次认证、补正、人工最终结论、正常更新、失效和重新认证不能只靠一个可覆盖状态表达。
2. 只有有效企业法人主办组织才能创建新市集；市集申请窗口、现实生命周期、公开状态和后续 Slice 5 内部完成质量不能混为一体。
3. 组织认证失效必须影响新市集和新参加决定，并对既有活动按正式六时间窗进入人工治理，而不是自动删除、自动恢复或静默形成参加决定。
4. 关键动作必须可重试而不形成重复认证结论、重复市集状态转换、重复待办或重复审计事实。
5. 游客只能读取明确发布的活动期市集最小公开结果，不能从错误、分页、编号或私有接口侧信道推断租户数据。

重要边界：

- Slice 1 是组织与市集基础，不是商户准入、商户认证、活动申请或现场履约系统。
- 平台管理员负责主办组织治理和组织认证人工最终结论；主办方管理员负责本组织市集管理；平台认证审核员、食品商户和游客不得被本文擅自授予主办组织最终结论职责。
- Slice 1 的公开成功只表示市集最小公开投影已经明确发布；不表示商户已认证、商户已获准参加、摊位已分配或活动已完成。
- 事实结束后的正常完成、带未解决异常的最小归档和公开收缩由 Slice 5 负责；Slice 1 只能产生其所需的事实结束和活动期公开基础。

## 2. 目标与非目标

### 2.1 目标

- 实现主办组织首次认证、补正、平台人工结论、正常更新、失效、重新认证的可追溯候选合同。
- 只允许认证通过且当前有效的企业法人组织创建新食品市集。
- 让市集的申请开放/停止、待开始、开始、事实结束、取消、终止具有可验证的互斥转换和历史。
- 复用 Slice 0 的成员/活动授权、责任指定、租户 ScopeGuard、NOTICE/TODO/AUDIT 和幂等合同。
- 提供不登录活动期公共浏览市集最小公开结果的基础，并显式隔离 Slice 5 的完整公开边界。
- 以 MySQL/InnoDB 事务、行锁/版本号、唯一约束和 Flyway 前向迁移实现可恢复的业务事实。
- 建立后端、前端、真实 MySQL、权限/租户、通知、审计和 Slice 0 回归测试合同。

### 2.2 非目标

- 不实现 Slice 2 及以后任何商户、活动申请、活动复核、摊位、现场、整改、归档或完整公开 API。
- 不新增租户表、系统角色、认证审批层级、复杂工作流、消息队列、Outbox 或新的会话体系。
- 不把 AI、OCR、外部证照联网核验或模拟适配器引入 Slice 1；MAT-ORG 只进入受控材料提交和人工处理链。
- 不用技术状态替代 04 的业务事实；内部枚举只用于稳定映射，必须保留正式业务标签和原因。
- 不在本文批准具体 UI 视觉或通知渠道；材料对象存储、人工生命周期命令和活动期公开字段按本轮已关闭决定执行。

## 3. 系统总览与技术实施方案（A）

### 3.1 组件

1. `Slice1Api`：暴露 ORG、MARKET 和活动期公共浏览的 HTTP 合同；只解析请求，不自行裁决租户。
2. `ScopeGuard`：复用 Slice 0 当前账户、角色、组织成员、活动授权和责任范围；所有私有读取/写入先经过 ScopeGuard。
3. `OrganizerCertificationService`：编排 MAT-ORG-001—003 提交、补正、正常更新、失效、重新认证和平台人工结论。
4. `MarketLifecycleService`：编排市集创建、申请窗口、现实生命周期、取消/终止和公开操作；不创建新的父级领域。
5. `PublicMarketProjectionService`：从同一 `food_market` 锚点按固定 allowlist 读取已发布最小公开投影；不读取认证原件、审核意见、内部责任、租户键或审计。
6. `Slice1Repository`：使用 MyBatis/MyBatis-Plus 当前项目持久化边界，所有写操作在明确事务内完成；不能用内存 Map 代替事实。
7. `Slice0Integration`：调用已冻结的成员、活动授权、责任指定、通知、待办、审计和幂等服务；不复制其表或合同。
8. `FrontendSlice1`：提供组织认证、补正/更新/重新认证、私有市集管理和公共浏览入口；不提供 Slice 2 页面。
9. `MaterialObjectAdapter`：通过 MinIO/S3 Compatible 私有接口执行对象流式写入/读取、MIME/magic bytes/size/SHA-256 校验和超时控制；只向业务层返回不透明 `objectRef` 与元数据，不返回物理 URL。

### 3.2 分层与唯一事实源

| 层 | 唯一职责 | 禁止事项 |
|---|---|---|
| API | 参数、Header、响应和错误包络 | 不从客户端声明推导租户、角色或当前责任。 |
| Application | 事务边界、前置条件、幂等、状态转换编排 | 不绕过 ScopeGuard 或数据库锁。 |
| Domain | 状态转换、材料范围、六时间窗、公开 allowlist | 不增加正式业务状态或材料。 |
| Persistence | MySQL 当前快照、追加历史、唯一性和 FK | 不用 Redis、缓存或 fixture 作为事实源。 |
| Cross-cutting | NOTICE/TODO/AUDIT、requestId、错误归一化 | 通知不能替代待办、业务事实或审计。 |
| Public read | 只读最小公开投影 | 不复用私有 DTO，不返回 `organizerRef`、tenant 或内部原因。 |

### 3.3 依赖

- MySQL/InnoDB：Slice 1 正式业务事实、历史、幂等、事务内审计和关键待办。
- Flyway：新的前向迁移；现有迁移校验和和顺序必须保持不变。
- Spring Boot、MyBatis/MyBatis-Plus、项目现有 JWT/Refresh/CSRF 和 ScopeGuard 实现。
- Slice 0 已冻结 `organizer`、`food_market`、`user_account`、成员、活动授权、责任、通知、待办、审计和幂等数据合同。
- MinIO/S3 Compatible 私有对象存储：只承载材料二进制对象；业务 API 不返回物理 URL，MySQL 只保存 `objectRef`、业务关联、SHA-256、MIME 和 size 等元数据。

## 4. 核心领域模型、标识和归一化

### 4.1 领域实体

#### 4.1.1 `OrganizerAnchor`

已有 `organizer` 锚点；它是租户边界和所有组织认证/市集外键的唯一父事实。Slice 1 不另建同义父表。

字段（已存在/从 Slice 0 读取）：

- `organizerRef` (`string`)：稳定外部引用，格式为 `<type-prefix>_<32位小写十六进制随机值>`；来自 MySQL 锚点，客户端不能伪造为授权事实。
- `organizerId` (`integer or null`)：仅供持久层内部使用；API 不返回。

#### 4.1.2 `OrganizerCertificationCurrent`

每个 `organizerRef` 一个当前视图；认证历史不覆盖在此视图之外。

字段（持久化）：

- `organizerRef` (`string`)：主键/外键。
- `currentEffectStatus` (`string`)：当前认证效力，只允许 `NOT_SUBMITTED`、`APPROVED_VALID`、`REJECTED`、`INVALIDATED`；审核、补正和重新认证中的处理码不属于本字段。
- `currentCertificationRef` (`string or null`)：最近形成当前认证效力的认证引用。
- `currentCaseRef` (`string or null`)：当前待处理提交/补正/更新/重新认证案件。
- `currentValidFrom` (`timestamp or null`)：正式结论支持时记录。
- `currentValidUntil` (`timestamp or null`)：正式依据支持时记录；本文不编造默认天数。
- `processKind` (`string or null`)：当前处理进度的类型，允许 `FIRST`、`CORRECTION`、`NORMAL_UPDATE`、`REAUTHENTICATION`。
- `processStatus` (`string or null`)：当前处理进度，允许 `IN_REVIEW`、`CORRECTION_REQUIRED`、`CLOSED`；无当前处理时与 `processKind` 同时为 null。
- `version` (`positive integer`)：乐观并发版本，每次当前视图变更递增。
- `updatedAt` (`timestamp`)。

`currentEffectStatus` 只表达当前认证效力，`processKind/processStatus` 只表达当前处理进度。正常更新时 MUST 保持 `currentEffectStatus=APPROVED_VALID` 并记录 `NORMAL_UPDATE + IN_REVIEW`；重新认证时 MUST 保留进入重新认证前的非有效效力事实，并记录 `REAUTHENTICATION + IN_REVIEW`，不得把处理进度伪装成新的效力状态。

#### 4.1.3 `OrganizerCertificationCase`

一次提交/补正/正常更新/重新认证案件，追加保存，不覆盖历史。

字段（持久化）：

- `caseRef` (`string`)：稳定案件引用。
- `organizerRef` (`string`)：外键。
- `caseKind` (`string`)：`FIRST`、`CORRECTION`、`NORMAL_UPDATE`、`REAUTHENTICATION`。
- `caseStatus` (`string`)：`SUBMITTED`、`UNDER_REVIEW`、`CORRECTION_REQUIRED`、`APPROVED`、`REJECTED`、`CLOSED`。
- `isCurrentProcess` (`boolean`)：当前未闭合案件唯一标志。
- `submittedByAccountRef` (`string`)：提交者，必须由 Slice 0 当前上下文解析。
- `submittedAt` (`timestamp`)。
- `decidedByAccountRef` (`string or null`)：平台管理员人工审核/结论者；其他角色不得写入审核决定或最终结论。
- `decisionCode` (`string or null`)：只允许 `CORRECTION_REQUIRED`、`APPROVED` 或 `REJECTED`；`CORRECTION_REQUIRED` 仅表示当前案件需要补正，不形成最终认证效力结论，`APPROVED`/`REJECTED` 才形成最终结论。
- `decisionReason` (`string or null`)：人工审核/结论理由；补正、拒绝、覆盖/失效必须有理由。
- `decidedAt` (`timestamp or null`)：审核决定或最终结论形成时间。
- `sourceCaseRef` (`string or null`)：补正/更新/重新认证的来源案件。
- `version` (`positive integer`)。

#### 4.1.4 `OrganizerMaterialSubmission`

只承接 `MAT-ORG-001`、`MAT-ORG-002`、`MAT-ORG-003`；材料名称、必选/条件性/不收集规则和具体字段以 02A 为唯一来源。

字段（持久化）：

- `materialRef` (`string`)：稳定引用。
- `caseRef` (`string`)：案件外键。
- `materialCode` (`string`)：只允许 `MAT-ORG-001`、`MAT-ORG-002`、`MAT-ORG-003`。
- `materialVersion` (`positive integer`)：同一案件内追加版本，不覆盖既有版本。
- `objectRef` (`string or null`)：MinIO/S3 私有对象引用；业务表不保存二进制内容，也不保存物理 URL。
- `objectSha256` (`string or null)`、`objectMime` (`string or null)`、`objectSizeBytes` (`integer or null`)：对象完整性和大小元数据；对象存在时四项对象元数据必须成组存在，size 最大 10 MiB。
- `structuredFacts` (`map<string, string> or null`)：仅包含 §5.3.1 封闭注册表中、且适用于当前 `materialCode` 的 02A 结构化事实键；键必须区分大小写逐字匹配，未知键、空键、重复键和不适用材料键一律拒绝，不能由本文或实现自行扩展。
- `submissionStatus` (`string`)：`SUBMITTED`、`CORRECTION_REQUIRED`、`ACCEPTED`、`REJECTED`。
- `visibilityClass` (`string`)：`PLATFORM_GOVERNANCE` 或 `ORGANIZER_OWN`；这是材料记录的授权分类，不产生工作人员原件可见权。
- `submittedByAccountRef` (`string`)。
- `submittedAt` (`timestamp`)。

#### 4.1.5 `OrganizerCertificationHistory`

领域追加历史；每条记录必须关联 Slice 0 `auditRef`，不能代替 `audit_log`。

字段（持久化）：`historyRef (string)`、`organizerRef (string)`、`caseRef (string or null)`、`fromEffectStatus (string or null)`、`toEffectStatus (string)`、`reasonCode (string)`、`reasonText (string or null)`、`actorAccountRef (string)`、`occurredAt (timestamp)`、`version (positive integer)`、`auditRef (string)`。

#### 4.1.6 `FoodMarketAnchor`

已有 `food_market` 锚点；它是市集唯一父事实。Slice 1 通过前向迁移增加当前生命周期/申请/公开字段，历史另用子表保存，不创建同义 `market` 父表。

新增或承接字段（持久化）：

- `marketRef` (`string`)：稳定外部引用。
- `organizerRef` (`string`)：锚点外键；以 MySQL 事实解析租户。
- `displayName` (`string or null`)：市集名称。
- `categoryCode` (`string or null`)：Slice 1 只接受食品类市集范围的正式代码。
- `regionCode` (`string or null`)：候选使用正式范围对应的金华市金东区代码；不得扩展其他地域事实。
- `venueSummary` (`string or null`)：公开/私有场地摘要，按投影 allowlist 输出。
- `plannedStartAt` (`timestamp or null`)、`plannedEndAt` (`timestamp or null`)：计划时间，不等同于事实开始/结束。
- `factStartedAt` (`timestamp or null)`、`factEndedAt` (`timestamp or null)`：现实事实时间；只有相应命令成功后写入。
- `lifecycleStatus` (`string or null`)：`CREATED_NOT_OPEN`、`WAITING_TO_START`、`STARTED`、`FACT_ENDED`、`CANCELED`、`TERMINATED`；既有未归类锚点为 null，不能擅自当作已创建业务市集。
- `applicationStatus` (`string or null`)：`NOT_OPEN`、`OPEN`、`STOPPED`。
- `publicStatus` (`string or null`)：`UNPUBLISHED`、`PUBLISHED`、`WITHDRAWN`。
- `demoDataFlag` (`boolean or null`)：演示/非真实数据标识；若为 true，公开投影 MUST 显著显示。
- `marketVersion` (`positive integer or null`)：并发版本。
- `createdByAccountRef` (`string or null)`、`createdAt (timestamp or null)`、`updatedAt (timestamp or null)`。

#### 4.1.7 `MarketApplicationPolicy`

市集申请开放前的条件配置；Slice 1 只保存配置，不接收或审核商户申请。

字段（持久化）：`policyRef (string)`、`marketRef (string)`、`conditionCodes (list of string)`、`materialCategoryCodes (list of string)`、`policyVersion (positive integer)`、`updatedByAccountRef (string)`、`updatedAt (timestamp)`。`materialCategoryCodes` 只能引用正式材料类别标识；不允许本文新增商户材料或把类别变为 Slice 2 认证。

#### 4.1.8 `MarketLifecycleHistory`

市集现实生命周期和申请窗口的追加历史。字段：`historyRef (string)`、`marketRef (string)`、`transitionCode (string)`、`fromLifecycleStatus (string or null)`、`toLifecycleStatus (string or null)`、`fromApplicationStatus (string or null)`、`toApplicationStatus (string or null)`、`reasonCode (string or null)`、`reasonText (string or null)`、`actorAccountRef (string)`、`occurredAt (timestamp)`、`version (positive integer)`、`auditRef (string)`。

#### 4.1.9 `MarketPublicProjection`

从 `food_market` 当前事实按固定 allowlist 计算的只读投影，不是第二事实源。

字段（归一化输出，且仅限以下 allowlist）：`marketRef (string)`、`displayName (string)`、`categoryCode (string)`、`regionCode (string)`、`venueSummary (string or null)`、`plannedStartAt (timestamp or null)`、`plannedEndAt (timestamp or null)`、`demoDataFlag (boolean)`。不得含 `organizerRef`、tenant/internal ID、认证及材料、`applicationStatus`、内部 `publicStatus`、`publishedAt`、内部 `updatedAt`、责任、审核、审计或内部原因。

#### 4.1.10 Slice 0 横切实体

`AccountContext`、`OrganizerMember`、`MarketAuthorization`、`ActivityReviewerAssignment`、`Notice`、`TodoItem`、`AuditLog`、`IdempotencyRecord` 的字段和生命周期均以 Slice 0 正式合同为唯一来源；本文只声明调用时机和回归要求，不重新定义表或字段。

### 4.2 稳定标识和归一化规则

- 外部引用统一为 `<type-prefix>_<32位小写十六进制随机值>`；生成使用密码学随机源，不能由名称、时间或自增值推导。
- `organizerRef`、`marketRef`、`caseRef`、`materialRef`、`historyRef` 是机器标识，所有 Map/缓存键和查询使用它们；展示名称不能作为键。
- 所有引用比较前 MUST `trim`，再按 ASCII 大小写敏感的规范格式校验；不接受大小写变体、空格或路径片段。
- `conditionCodes`、`materialCategoryCodes` 比较前去除两端空白、去重、按字典序保存；空列表表示“未配置”，不能自动解释为“无条件”或“全部通过”。
- 时间统一使用带时区输入解析为服务端 UTC 的 `DATETIME(6)`；响应使用 ISO-8601 UTC；计划时间与事实时间分开比较。
- 分页统一使用 `pageNum`、`pageSize`，默认值分别为 1、10，`pageSize` 最大 100；分页必须采用稳定、确定性的排序，禁止因翻页改变既有业务过滤或可见性。
- `reasonText`、场地和公开文本按 UTF-8 计数并有长度上限；错误响应不回显未清洗的内部 SQL、堆栈、文件地址或跨租户名称。

## 5. 主办组织认证合同（A / ORG）

### 5.1 责任和可见性

- `ORGANIZER_ADMIN` 只能提交、补正、查看和更新本组织；其权限来自 Slice 0 成员关系和当前组织范围。
- `PLATFORM_ADMIN` 负责组织治理和主办组织认证人工最终结论；最终结论不得由 AI、自动规则、食品商户、游客或活动审核责任人形成。
- `ORGANIZER_STAFF` 不获得组织认证原件、材料对象或认证提交/补正/结论权限；只有在 Slice 0 已冻结的既有组织/活动授权范围内，按正式规则查看完成其业务职责所需的最小业务状态。本文不新增组织认证补正协助授权或材料可见性。
- `PLATFORM_CERT_REVIEWER` 不因本包自动获得主办组织最终结论权限。
- 跨租户、隐藏对象和随机引用统一采用 Slice 0 中性 404，不通过消息、数量、分页或响应大小证明对象存在。

### 5.2 认证状态和流程叠加

组织认证使用“当前认证效力 + 当前处理进度”两个事实维度，二者不得互相代替：

1. 首次认证：保持 `currentEffectStatus=NOT_SUBMITTED`，建立 `processKind=FIRST`、`processStatus=IN_REVIEW`；需要补正时由既有人工审核 operation 以 `decisionCode=CORRECTION_REQUIRED` 将处理进度改为 `CORRECTION_REQUIRED`，人工最终结论才把效力改为 `APPROVED_VALID` 或 `REJECTED`。
2. 人工审核/结论：平台管理员只能基于 MAT-ORG-001—003 和正式依据形成 `CORRECTION_REQUIRED`、`APPROVED` 或 `REJECTED`；其中补正决定不是最终结论，理由、依据、操作者和时间 MUST 追加审计。
3. 正常更新/提前续期：当前认证仍为 `currentEffectStatus=APPROVED_VALID` 时建立 `processKind=NORMAL_UPDATE`、`processStatus=IN_REVIEW`；原认证继续有效，更新进度不能自动把当前效力变为失效。更新结论的具体有效期和不通过效果 MUST 依正式业务规则和人工事实处理，不能凭本文编造默认天数。
4. 失效：已过期、已失效、已撤回/撤销/吊销/注销或已确认实质变化时，将当前效力置为 `INVALIDATED`，保留原认证和原因；不得用正常更新路径掩盖失效。
5. 重新认证：开始重新认证时保留进入前的非有效 `currentEffectStatus`（通常为 `NOT_SUBMITTED`、`REJECTED` 或 `INVALIDATED`），只建立 `processKind=REAUTHENTICATION`、`processStatus=IN_REVIEW`；期间当前资格不可用于创建新市集。成功后形成新的 `APPROVED_VALID` 和新认证引用，失败则保留对应非有效效力事实并形成正式结束结果。
6. 补正只追加材料版本和处理记录，不覆盖原材料、原结论或原理由；补正提交后当前处理进度回到 `CORRECTION/IN_REVIEW`，由平台管理员重新人工审核或形成最终结论。

### 5.2.1 既有人工审核 operation 的补正闭环

本节只闭合已有 `POST /organizers/{organizerRef}/certification/decision`（`decideOrganizerCertification`），不新增 operation、角色或状态；`CORRECTION_REQUIRED` 是已有处理状态在既有 `decisionCode` 中的非最终审核决定。

- **请求合同**：继续使用 `OrganizerCertificationDecisionRequest` 的既有字段和 `required: [caseRef, expectedVersion, decisionCode, reason]`；`decisionCode` 枚举为 `CORRECTION_REQUIRED`、`APPROVED`、`REJECTED`。`reason` 为非空、最多 2000 个字符；当 `decisionCode=CORRECTION_REQUIRED` 时，它就是必须提供的补正理由/补正要求，不新增 `correctionReason` 字段。`validFrom`、`validUntil` 仅适用于正式通过结论，补正决定不得填写。
- **前置条件**：调用者必须是既有 `PLATFORM_ADMIN`；`caseRef` 必须是本组织 `isCurrentProcess=true` 的当前案件；当前 `processStatus=IN_REVIEW` 且 `caseStatus` 为 `SUBMITTED` 或 `UNDER_REVIEW`；`expectedVersion` 必须匹配当前视图和案件版本。平台必须在事务内锁定当前视图/当前案件后再次校验这些条件。
- **补正迁移**：接受 `CORRECTION_REQUIRED` 后，当前案件 `caseStatus` 变为 `CORRECTION_REQUIRED`，当前视图 `processStatus` 变为 `CORRECTION_REQUIRED`，`currentEffectStatus`、当前认证引用及有效期保持不变；案件记录 `decisionCode`、`decisionReason`、审核账户和审核时间，但该记录不表示最终认证结论。
- **待办、通知、审计**：同一事务内追加 Slice 0 `audit_log`（`FR-ORG-02`、案件引用、前后处理状态、补正理由、操作者、版本）并写入一个具有既有来源事件唯一性的关键 `todo_item`；事务提交后发送既有通知。关键待办或事务内审计失败必须回滚并沿用既有 `RequiredTodoUnavailable`；通知失败不得回滚已提交事实，也不得再次写入业务决定。
- **后续补正提交**：既有 `submitOrganizerCertificationCorrection` 仅在当前处理进度为 `CORRECTION_REQUIRED` 时接受；补正请求以 `sourceCaseRef` 指向已要求补正的案件，追加新的 `CORRECTION` 案件/材料版本，旧案件和旧材料不覆盖，当前视图保持原 `currentEffectStatus` 并转为 `processKind=CORRECTION`、`processStatus=IN_REVIEW`，新案件初始为 `SUBMITTED`。补正材料提交成功后再次进入同一人工审核 operation；平台管理员可以再次要求补正，或以 `APPROVED`/`REJECTED` 形成最终结论。
- **幂等和并发**：该既有审核 operation 继续使用 Slice 0 `Idempotency-Key`；相同作用域和相同请求体回放原响应，不重复追加决定、审计或关键待办；相同 key 的不同请求体返回 `409 IDEMPOTENCY_KEY_CONFLICT`。所有状态转换使用当前视图/案件锁和 `expectedVersion`，版本不匹配返回 `409 CONCURRENCY_CONFLICT` 且不写成功审计、历史或待办。

上述迁移只使用既有 `IN_REVIEW`、`CORRECTION_REQUIRED`、`CLOSED`、`SUBMITTED`、`UNDER_REVIEW`、`APPROVED`、`REJECTED` 等状态，不增加业务状态；`currentEffectStatus` 与处理进度继续严格分离。

### 5.3 MAT-ORG-001—003 责任闭合

| 材料标识 | Slice 1 技术承接 | 提交/形成/确认责任 | 禁止事项 |
|---|---|---|---|
| `MAT-ORG-001` | 作为组织认证案件的材料版本记录，绑定 `caseRef` 和 `objectRef`/结构化事实。 | 由 02A 定义的主办组织获授权业务参与者提交；平台管理员按正式规则核对并确认，组织管理员可查看本组织结果。 | 不把材料改写成新增角色、统一必收规则或自动通过事实。 |
| `MAT-ORG-002` | 同上；缺失、模糊、不可辨认或适用性不明进入补正/人工核对；对象上传须完成 MIME、magic bytes、size 和 SHA-256 校验。 | 提交、形成和确认按 02A 的责任分离；平台管理员保留最终人工事实。 | 不以 AI、自动检查或其他组织活动事实替代确认。 |
| `MAT-ORG-003` | 同上；材料版本追加，跨案件/跨租户不可复用为未经授权的事实。 | 按 02A 的适用规则和可见性确认；具体条件不在本文重述。 | 不将不收集项、无关材料或其他租户材料写入合格依据。 |

实现 MUST 在材料注册表中逐项读取 02A 的原始适用规则；本文不复制材料名称、法规效力、条件性判断和留存年限。下述 §5.3.1 仅把 02A 已明确的组织材料事实词汇绑定为后端 canonical key，不形成第二份材料权威，也不扩展 02A 事实。

#### 5.3.1 `structuredFacts` 标准键注册表（Slice 1 封闭绑定）

02A 仍是唯一事实权威。本表只登记 MAT-ORG-001—003 中能够从 02A 原文直接对应的事实词汇；canonical key 采用稳定 lowerCamelCase 标识，但不增加新的事实含义。所有注册值均为字符串，因为 `structuredFacts` 的既有外部类型是 `map<string, string>`。

| canonical key | 02A 直接语义 | 适用材料 | 材料适用/必填 | value type | 键级必填 | 最大数量/长度 | 是否允许重复 |
|---|---|---|---|---|---|---|---|
| `registrationSubject` | 登记主体 | `MAT-ORG-001` | 必须；企业法人主办组织 | `string` | 02A 未单独规定键级必填；不得由本表升级为强制键 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `unifiedSocialCreditCode` | 统一代码 | `MAT-ORG-001` | 必须；企业法人主办组织 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `organizationName` | 名称 | `MAT-ORG-001` | 必须；企业法人主办组织 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `legalRepresentative` | 法定代表人 | `MAT-ORG-001` | 必须；企业法人主办组织 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `registrationStatus` | 登记状态 | `MAT-ORG-001` | 必须；企业法人主办组织 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `platformContactPerson` | 联系人 | `MAT-ORG-002` | 必须；企业法人主办组织 | `string` | 02A 未单独规定键级必填；缺失/模糊仍按既有人工补正规则处理 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `platformContactMethod` | 联系方式 | `MAT-ORG-002` | 必须；企业法人主办组织 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `authorizedPerson` | 被授权人 | `MAT-ORG-003` | 条件性；提交人不是依法可代表主体者或无法用电子营业执照授权关系验证时 | `string` | 02A 未单独规定键级必填；仅在材料适用时允许 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `authorizationScope` | 授权范围 | `MAT-ORG-003` | 同上 | `string` | 同上 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |
| `authorizationTerm` | 期限 | `MAT-ORG-003` | 同上 | `string` | 同上；不擅自规定日期格式 | 每个对象键最多 1 个；值长度未由 02A 规定 | 否 |

注册表边界和校验规则如下：

1. 注册表对 Slice 1 的 MAT-ORG-001—003 是封闭集合；不在本表的键均为未授权键。02A 中未形成可独立映射的“基本信息”“责任关系”“当前有效”等宽泛语义，以及仅在跨材料 AI 辅助清单中出现、但未明确归属上述组织材料的地址、证照编号、有效期、`isValid` 等，均不得被实现自行拆成新键。
2. key 比较区分大小写，必须逐字匹配 canonical key；不 trim、不大小写折叠、不接受别名。空字符串键、全空白键、前后带空白的近似键均按未知/非法键拒绝。
3. 未知键、不适用当前 `materialCode` 的注册键、`null` 键、非字符串值和重复键均拒绝，沿用现有 `ValidationFailed` 请求错误合同；未知键不得采用“忽略后继续”的实现。原始 JSON 解析必须检测重复成员名，不得采用后写覆盖前写。
4. `structuredFacts` 允许为空或为 `null`，但一旦出现键，必须满足本表；空字符串值不被转换为其他类型，02A 未规定其长度或格式，不能据此自动形成通过/拒绝结论，交由既有人工审核/补正规则处理。
5. 既有 OpenAPI `maxProperties: 100` 保持不变；由于本表封闭且同键不可重复，单个材料的有效键上限实际为 MAT-ORG-001 五个、MAT-ORG-002 两个、MAT-ORG-003 三个。不得通过数组、逗号拼接或重复键表达未授权的多值事实。

### 5.4 组织操作和局部错误

| 操作 | 成功结果 | 局部错误 |
|---|---|---|
| 首次提交 | 形成 `FIRST` 案件、三类材料版本，当前效力保持 `NOT_SUBMITTED`，处理进度为 `FIRST/IN_REVIEW`，并写事务内审计/关键待办。 | 无组织锚点、无权限、重复当前案件、材料代码越界、必需输入缺失。 |
| 补正提交 | 仅在处理进度为 `CORRECTION_REQUIRED` 或正式允许的补正点追加版本，当前效力不被补正动作伪造改变，返回人工审核。 | 当前不是补正点、跨租户、材料不适用、旧版本覆盖。 |
| 正常更新 | 当前有效事实保持有效，形成 `NORMAL_UPDATE` 处理进度。 | 当前已失效/撤销/实质变化，应改走重新认证；并发版本冲突。 |
| 重新认证 | 保留对应非有效 `currentEffectStatus`，形成 `REAUTHENTICATION/IN_REVIEW` 新案件，资格不可用于新市集创建。 | 无失效依据、案件未闭合、缺材料、人工拒绝。 |
| 平台人工结论 | 形成新的当前认证效力或拒绝结果，追加理由和审计。 | 非平台管理员、无理由、案件版本过期、重复结论。 |
| 失效/治理记录 | 保留历史、设置失效原因并触发组织失效六时间窗治理。 | 伪造外部事实、目标不可见、操作范围不合法。 |

### 5.5 ORG FR 候选追踪

下表是 FR 到候选操作的技术追踪，不改写 05 的 FR 正文；如 FR 正文与操作名有差异，以正式 FR 语义为准并在批准前修订本表。

| FR | 候选实现承载 | 必须闭合的结果 |
|---|---|---|
| `FR-ORG-01` | 主办组织认证提交 | 首次提交及 MAT-ORG-001—003 受控材料对象/结构化事实进入当前案件，组织范围隔离。 |
| `FR-ORG-02` | 人工审核、补正、通过或不通过 | 补正只追加版本；平台管理员人工形成通过/不通过结论、理由、审计、关键待办。 |
| `FR-ORG-03` | 正常更新/提前续期 | 原有效认证继续有效，`currentEffectStatus=APPROVED_VALID` 与更新处理进度并行记录。 |
| `FR-ORG-04` | 认证失效及六时间窗人工治理 | 失效原因、组织失效 W1—W6、暂停/恢复重检和历史留存闭合。 |
| `FR-ORG-05` | 重新认证 | 保留对应非有效效力事实，重新认证处理进度和成功/失败人工结果可追溯。 |
| `FR-ORG-06` | 平台治理视图（MVP 冲刺） | 平台治理列表、详情、资源限定历史和最小状态可见，跨租户中性 404。 |

## 6. 市集合同与生命周期（A / MARKET）

### 6.1 创建门禁

市集创建 MUST 同时满足：

1. 当前账户为 `ORGANIZER_ADMIN`，且 Slice 0 当前成员关系、组织范围和操作权限有效。
2. `organizer` 锚点真实存在并由 MySQL 解析。
3. 组织 `currentEffectStatus=APPROVED_VALID`，且不存在把资格置为不可用的重新认证/失效处理事实。
4. 市集属于正式范围的食品类美食市集和金华市金东区范围；不通过客户端文字绕过范围校验。
5. 申请条件和活动专项材料类别以受控代码保存；Slice 1 不创建申请记录或商户认证记录。
6. 初始结果为“已创建未开放、未公开”；创建 MUST NOT 自动开放申请或自动公开。

### 6.2 分离的三条状态轴

| 轴 | 状态 | 说明 |
|---|---|---|
| 现实生命周期 | `CREATED_NOT_OPEN`、`WAITING_TO_START`、`STARTED`、`FACT_ENDED`、`CANCELED`、`TERMINATED` | 只表达食品市集现实存在和进展；不表达 Slice 5 正常完成或归档。 |
| 申请窗口 | `NOT_OPEN`、`OPEN`、`STOPPED` | 可在待开始前开放/停止；不等于已有申请或参加决定。Slice 1 不承接申请数据。 |
| 公开投影 | `UNPUBLISHED`、`PUBLISHED`、`WITHDRAWN` | 只有明确发布动作可变更；不因创建、开放或开始自动公开。 |

`WAITING_TO_START` 是“已停止申请并等待现实开始”的技术映射；如果正式 04 对同一业务事实使用不同显示词，API 可使用稳定技术码，但 MUST 返回正式显示标签。

### 6.3 允许转换

| 命令 | 前置 | 成功转换 | 不允许 |
|---|---|---|---|
| 创建 | 组织有效、责任域可用、输入完整 | `null → CREATED_NOT_OPEN`，申请 `NOT_OPEN`，公开 `UNPUBLISHED` | 重复创建同一外部引用、组织失效、自动公开。 |
| 开放申请 | 生命周期 `CREATED_NOT_OPEN`、申请轴为 `NOT_OPEN`/`STOPPED`、组织仍有效、责任指定满足 Slice 0 合同 | 申请 `NOT_OPEN/STOPPED → OPEN` | 已进入 `WAITING_TO_START`、已开始、已结束、已取消/终止、责任缺位。 |
| 停止申请 | 生命周期 `CREATED_NOT_OPEN` 且申请 `OPEN` | 申请 `OPEN → STOPPED`；生命周期保持 `CREATED_NOT_OPEN` | 已进入 `WAITING_TO_START`、已结束、已取消/终止或重复产生第二条事实。 |
| 待开始（`ready-to-start`） | 生命周期 `CREATED_NOT_OPEN`、申请 `STOPPED` 且已具备开始前条件；由有权操作者明确命令 | 生命周期进入 `WAITING_TO_START`，追加历史、审计和必要待办 | 通过查询时间自动改写状态；不得由计划时间触发。 |
| 开始 | 仅 `WAITING_TO_START`，开始责任和事实条件满足 | 生命周期 `WAITING_TO_START → STARTED`，写 `factStartedAt` | 从 `CREATED_NOT_OPEN`、取消/终止/事实结束直接开始；不得由计划时间触发。 |
| 事实结束 | `STARTED`，有结束事实 | `STARTED → FACT_ENDED`，写 `factEndedAt`；公开和 Slice 5 后续各自处理 | 直接标记正常完成或归档。 |
| 取消 | 开始前未事实开始 | 当前生命周期 → `CANCELED`，保留原因和历史 | 已开始后用取消替代终止。 |
| 终止 | 已开始且存在终止事实 | 当前生命周期 → `TERMINATED`，保留原因和历史 | 用终止覆盖正常事实结束；无理由终止。 |
| 发布/撤回 | 最小公开字段完整/撤回条件满足 | 公开轴 `UNPUBLISHED/ WITHDRAWN ↔ PUBLISHED` 按正式允许动作变更 | 把发布当作认证、参加决定或归档。 |

`ready-to-start`、`start` 和 `fact-end` 均为人工明确命令。`plannedStartAt`、`plannedEndAt` 只保存计划信息，MUST NOT 自动改变任何状态；Slice 1 不建设定时开始/结束任务。

### 6.4 Slice 1 公开基础与 Slice 5 边界

- 只有内部 `publicStatus=PUBLISHED` 的市集进入公共列表/详情；该内部字段不出现在公共响应。
- Slice 1 公开投影严格只返回 `marketRef`、`displayName`、`categoryCode`、`regionCode`、`venueSummary`、`plannedStartAt`、`plannedEndAt`、`demoDataFlag`；禁止返回 `organizerRef`、tenant/internal ID、认证及材料、`applicationStatus`、内部 `publicStatus`、`publishedAt`、内部 `updatedAt`、责任、审核、审计和内部原因。
- Slice 1 不公开商户或摊位，因为相应对象由 Slice 3/4/5 承接；不提前创建商户公开记录。
- `FACT_ENDED` 不自动让 Slice 1 生成 Slice 5 的“最小历史摘要公开”；活动后公开收缩和继续公开依据由 Slice 5 决定。
- 模拟市集公开时 `demoDataFlag` MUST 为 true 且前端显著标识“演示数据/非真实活动”。
- 活动期公开发布/撤回只追踪 `PUBLIC-MGMT-01/03` 的 Slice 1 基础，游客公共列表/详情只追踪 `PUB-01/02` 的 Slice 1 基础；这些公开能力绝不能映射为 `FR-MARKET-05`。

### 6.5 MARKET FR 候选追踪

下表只做实现承载追踪，不新增市场业务事实：

| FR | 候选实现承载 | 必须闭合的结果 |
|---|---|---|
| `FR-MARKET-01` | 市集准备、创建、编辑 | 有效组织、地域、食品类范围、初始未开放/未公开和并发版本。 |
| `FR-MARKET-02` | 申请窗口管理 | 申请开放/停止、申请策略、责任/组织门禁重新校验；Slice 1 不接申请数据。 |
| `FR-MARKET-03` | 待开始、进行中、事实结束 | `ready-to-start` 可达 `WAITING_TO_START`，仅其允许 `start`，`fact-end` 人工明确。 |
| `FR-MARKET-04` | 取消/终止 | 开始前取消、进行中终止互斥，理由、历史、审计和幂等闭合。 |
| `FR-MARKET-05` | 主办组织认证异常六时间窗人工治理 | 认证失效联动 W1—W6，人工暂停/恢复/重检、TODO/AUDIT 闭合；不承载公开发布/撤回。 |

## 7. 组织失效六时间窗和跨对象联动

### 7.1 六时间窗的技术封装

以下是对正式六时间窗的技术命名，不新增业务阶段；每个时间窗的正式语义、允许操作和最迟节点以 04 为唯一来源。取消/终止是生命周期异常分支，不另造第六时间窗；其治理仍按发生时所处的 W1—W6 事实窗口执行：

| 代码 | 正式事实对应的候选标签 | Slice 1 强制处理 |
|---|---|---|
| `ORG_INVALID_W1` | 创建市集前 | 不存在市集业务事实；立即阻止创建，不生成占位活动。 |
| `ORG_INVALID_W2` | 市集已创建但未开放申请 | 保留市集和历史；阻止依赖有效组织的新开放和其他高影响转换，只允许正式人工治理动作。 |
| `ORG_INVALID_W3` | 接收/处理申请期间（已有申请但尚未作决定） | 不新增或自动形成参加决定；已有申请及处理结果交由正式责任人人工治理。Slice 1 不创建申请事实。 |
| `ORG_INVALID_W4` | 已作参加决定、活动未开始 | 保留已作决定和市集历史；开始前高影响动作须人工重检，不因恢复自动放行。 |
| `ORG_INVALID_W5` | 活动进行中 | 保留已发生现实事实；后续现场/终止/事实结束动作按正式责任和人工治理执行。 |
| `ORG_INVALID_W6` | 活动事实已结束/归档 | 保留事实结束和归档历史；默认只读，更正不能以恢复组织覆盖既有结果。 |

所有时间窗共通 MUST：

- 禁止创建新市集和形成新的活动参加决定；
- 保留组织认证、活动、公开、通知和审计历史；
- 组织恢复 MUST 由平台管理员形成正式恢复事实；活动侧由活动审核责任人重检组织认证、活动条件、责任指定和申请事实；
- 恢复后只能回到最近合法处理点或形成准确结束，MUST NOT 自动形成参加决定；
- 通知只提醒和待办，不代替恢复、授权、认证或审计。

### 7.2 认证失效与正常更新的分离

- `currentEffectStatus=APPROVED_VALID` 且 `processKind=NORMAL_UPDATE`、`processStatus=IN_REVIEW` 不触发组织失效六时间窗，除非正式事实另确认过期、失效、撤销或实质变化。
- `processKind=REAUTHENTICATION` 或 `currentEffectStatus=INVALIDATED/REJECTED/NOT_SUBMITTED` 时，创建服务、开放申请服务和需要组织有效性的状态命令必须重新查询当前事实；处理进度不得被解释为当前认证效力。
- 已经产生的市集和公开记录不因组织失效自动删除；撤回/收缩必须是正式业务动作并保留历史。

## 8. 持久化、事务、幂等和并发（B / D）

### 8.1 事务边界

#### T1 组织首次提交/补正/更新/重新认证

同一个 MySQL 事务内完成：锁定 `organizer` 锚点和 `organizer_certification_current`、校验 ScopeGuard、校验 MAT-ORG 适用代码和对象元数据、追加 case/material/history、更新 current、追加 Slice 0 `audit_log`、写入正式要求的 `todo_item`。任何关键待办或事务内审计失败，整体回滚；对象二进制不进入 MySQL。

#### T2 平台人工结论/失效

锁定当前视图和当前案件，检查版本和操作者，追加不可变审核决定/结论或失效历史，更新 current，写事务内审计和必要待办。提交后再执行通知；通知失败不回滚 T2。

#### T3 市集创建

同一事务内锁定组织当前认证、组织锚点和必要 Slice 0 责任/授权事实；插入 `food_market` 当前扩展字段、申请策略、生命周期历史、审计和必要待办。创建不自动创建责任指定；责任仍使用 Slice 0 冻结操作。

#### T4 市集命令/公开动作

锁定 `food_market`，在锁内再次读取组织当前认证、成员/活动授权和责任状态，检查 `expectedVersion`，按命名命令更新状态轴和事实时间，追加历史、审计和必要待办。`ready-to-start` 只能形成 `WAITING_TO_START`，`start` 只接受 `WAITING_TO_START`，`fact-end` 只由人工明确命令形成。提交后发送通知。

#### T5 材料原件读取

先在 MySQL 事务内解析当前账户、组织/案件/材料关联并通过业务授权，追加文件访问 `audit_log`；审计提交成功后才从私有 MinIO/S3 流式读取。任何授权或审计失败均不得读取对象字节，任何对象服务失败均不伪造成功访问。

### 8.2 幂等

- 所有安全重试业务写操作 MUST 接收 Slice 0 `Idempotency-Key`，最大长度、保存 7 天、哈希和回放 Header 完全复用 Slice 0。
- 幂等作用域至少包括当前账户、HTTP 方法、规范化路径和 key；请求体哈希不同必须返回 `409 IDEMPOTENCY_KEY_CONFLICT`，不得执行第二次业务写入。
- 同语义回放 MUST 返回原业务响应 body、原状态码和 `Idempotency-Replayed: true`；首个响应为 `false`。
- 幂等记录和业务事实必须在同一事务中形成可恢复结果；不能只放内存或 Redis。
- 通知发送不属于业务幂等事实；通知失败可重试，但不能再次写成功业务结论。

### 8.3 并发

- 所有非幂等状态转换 MUST 使用 `SELECT ... FOR UPDATE` 锁定当前锚点/当前视图，或使用等价的数据库版本条件更新；不能只依赖前端按钮禁用。
- `expectedVersion` 不匹配返回 `409 CONCURRENCY_CONFLICT`，不写业务成功审计、历史或待办。
- 组织当前案件、当前有效认证、市集当前状态轴必须有数据库唯一约束，禁止双当前、双开放、重复公开或双事实结束。
- 并发通知不改变业务结论；关键待办唯一性由 Slice 0 来源事件/唯一约束保证。

## 9. MySQL 物理设计与 Flyway 前向迁移（B）

### 9.1 物理约束

- 存储引擎 MUST 为 InnoDB；时间列使用 `DATETIME(6)`，服务端按 UTC 写入。
- 外部引用使用 `VARCHAR(64)`，由 `CHECK` 约束和应用层同时校验；不得使用可枚举名称作主键。
- 状态使用 `VARCHAR` + `CHECK ... ENFORCED`，不使用 MySQL ENUM 锁死未来物理迁移；未知业务状态不得被静默当作成功。
- JSON 只用于 02A/活动条件的受控扩展；必须 `JSON_VALID`，并由应用层按正式代码表校验。
- 历史表追加写入，禁止 UPDATE/DELETE 业务历史；更正通过新行和 `auditRef` 关联。

### 9.2 Slice 1 新增表和 Slice 0 锚点扩展

下表是候选物理对象。`organizer`、`food_market` 的既有主键/唯一键名称必须沿用 `DATABASE.md` 已批准定义；以下逻辑外键使用其正式外部引用唯一键，不创建第二个父表。

| 表 | 作用 | 关键约束 |
|---|---|---|
| `organizer_certification_current` | 每组织一个当前认证/处理视图 | PK/FK `organizer_ref`；`version`；状态 CHECK。 |
| `organizer_certification_case` | 首次、补正、更新、重新认证案件 | PK `case_ref`；组织 FK；生成列 `current_process_marker` + `(organizer_ref, marker)` 当前唯一。 |
| `organizer_certification_material` | MAT-ORG-001—003 追加版本 | `(case_ref, material_code, material_version)` 唯一；材料代码 CHECK；不存二进制。 |
| `organizer_certification_history` | 组织状态变更的领域历史 | PK `history_ref`；FK `audit_ref`；禁止覆盖。 |
| `food_market` 前向扩展列 | 现有市集锚点的当前现实生命周期/申请/公开轴 | 不新建 `market` 父表；新建 Slice 1 行必须写完整；既有未归类行不得冒充已创建市集。 |
| `food_market_application_policy` | 条件和专项材料类别配置 | `market_ref` 唯一 FK；JSON 有效；版本化。 |
| `food_market_lifecycle_history` | 生命周期/申请窗口转换历史 | `market_ref` FK；状态前后值、原因、版本、auditRef。 |
| `food_market_publication_history` | 发布/撤回历史 | `market_ref` FK；动作、原因、公开字段版本、auditRef。 |

### 9.3 候选 DDL 形状

以下 SQL 只描述候选物理合同，不执行。真正迁移前 MUST 用 `DATABASE.md` 和现有 V1/V2 元数据核对既有列名、长度、字符集、索引名和外部引用唯一键；任一不一致立即停止。

```sql
CREATE TABLE organizer_certification_current (
    organizer_ref VARCHAR(64) NOT NULL,
    current_effect_status VARCHAR(32) NOT NULL,
    current_certification_ref VARCHAR(64) NULL,
    current_case_ref VARCHAR(64) NULL,
    current_valid_from DATETIME(6) NULL,
    current_valid_until DATETIME(6) NULL,
    process_kind VARCHAR(32) NULL,
    process_status VARCHAR(32) NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (organizer_ref),
    CONSTRAINT chk_org_cert_current_effect_status CHECK (
      current_effect_status IN ('NOT_SUBMITTED','APPROVED_VALID','REJECTED','INVALIDATED')
    ),
    CONSTRAINT chk_org_cert_process_kind CHECK (
      process_kind IS NULL OR process_kind IN ('FIRST','CORRECTION','NORMAL_UPDATE','REAUTHENTICATION')
    ),
    CONSTRAINT chk_org_cert_process_status CHECK (
      process_status IS NULL OR process_status IN ('IN_REVIEW','CORRECTION_REQUIRED','CLOSED')
    ),
    CONSTRAINT chk_org_cert_process_pair CHECK (
      (process_kind IS NULL AND process_status IS NULL)
      OR (process_kind IS NOT NULL AND process_status IS NOT NULL)
    ),
    CONSTRAINT fk_org_cert_current_organizer
      FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_case (
    case_ref VARCHAR(64) NOT NULL,
    organizer_ref VARCHAR(64) NOT NULL,
    case_kind VARCHAR(32) NOT NULL,
    case_status VARCHAR(32) NOT NULL,
    is_current_process TINYINT(1) NOT NULL DEFAULT 1,
    current_process_marker TINYINT(1)
      GENERATED ALWAYS AS (CASE WHEN is_current_process = 1 THEN 1 ELSE NULL END) STORED,
    submitted_by_account_ref VARCHAR(64) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    decided_by_account_ref VARCHAR(64) NULL,
    decision_code VARCHAR(32) NULL,
    decision_reason VARCHAR(2000) NULL,
    decided_at DATETIME(6) NULL,
    source_case_ref VARCHAR(64) NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (case_ref),
    UNIQUE KEY uq_org_cert_current_case (organizer_ref, current_process_marker),
    KEY idx_org_cert_case_org_time (organizer_ref, submitted_at DESC),
    CONSTRAINT chk_org_cert_case_kind CHECK (
      case_kind IN ('FIRST','CORRECTION','NORMAL_UPDATE','REAUTHENTICATION')
    ),
    CONSTRAINT chk_org_cert_case_status CHECK (
      case_status IN ('SUBMITTED','UNDER_REVIEW','CORRECTION_REQUIRED','APPROVED','REJECTED','CLOSED')
    ),
    CONSTRAINT chk_org_cert_decision CHECK (
      decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED','APPROVED','REJECTED')
    ),
    CONSTRAINT fk_org_cert_case_organizer
      FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref),
    CONSTRAINT fk_org_cert_case_submitter
      FOREIGN KEY (submitted_by_account_ref) REFERENCES user_account (account_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_material (
    material_ref VARCHAR(64) NOT NULL,
    case_ref VARCHAR(64) NOT NULL,
    material_code VARCHAR(32) NOT NULL,
    material_version BIGINT UNSIGNED NOT NULL,
    object_ref VARCHAR(256) NULL,
    object_sha256 CHAR(64) NULL,
    object_mime VARCHAR(64) NULL,
    object_size_bytes BIGINT UNSIGNED NULL,
    structured_facts JSON NULL,
    submission_status VARCHAR(32) NOT NULL,
    visibility_class VARCHAR(40) NOT NULL DEFAULT 'ORGANIZER_OWN',
    submitted_by_account_ref VARCHAR(64) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    PRIMARY KEY (material_ref),
    UNIQUE KEY uq_org_cert_material_version (case_ref, material_code, material_version),
    KEY idx_org_cert_material_case (case_ref, material_code),
    CONSTRAINT chk_org_cert_material_code CHECK (material_code IN ('MAT-ORG-001','MAT-ORG-002','MAT-ORG-003')),
    CONSTRAINT chk_org_cert_material_json CHECK (structured_facts IS NULL OR JSON_VALID(structured_facts)),
    CONSTRAINT chk_org_cert_material_object_metadata CHECK (
      (object_ref IS NULL AND object_sha256 IS NULL AND object_mime IS NULL AND object_size_bytes IS NULL)
      OR (object_ref IS NOT NULL AND object_sha256 IS NOT NULL
          AND object_mime IN ('application/pdf','image/jpeg','image/png')
          AND object_size_bytes BETWEEN 1 AND 10485760)
    ),
    CONSTRAINT chk_org_cert_material_sha256 CHECK (
      object_sha256 IS NULL OR object_sha256 REGEXP '^[0-9a-fA-F]{64}$'
    ),
    CONSTRAINT chk_org_cert_material_visibility CHECK (
      visibility_class IN ('PLATFORM_GOVERNANCE','ORGANIZER_OWN')
    ),
    CONSTRAINT chk_org_cert_material_status CHECK (
      submission_status IN ('SUBMITTED','CORRECTION_REQUIRED','ACCEPTED','REJECTED')
    ),
    CONSTRAINT fk_org_cert_material_case
      FOREIGN KEY (case_ref) REFERENCES organizer_certification_case (case_ref),
    CONSTRAINT fk_org_cert_material_submitter
      FOREIGN KEY (submitted_by_account_ref) REFERENCES user_account (account_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_history (
    history_ref VARCHAR(64) NOT NULL,
    organizer_ref VARCHAR(64) NOT NULL,
    case_ref VARCHAR(64) NULL,
    from_effect_status VARCHAR(32) NULL,
    to_effect_status VARCHAR(32) NOT NULL,
    reason_code VARCHAR(64) NOT NULL,
    reason_text VARCHAR(2000) NULL,
    actor_account_ref VARCHAR(64) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    version BIGINT UNSIGNED NOT NULL,
    audit_ref VARCHAR(64) NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_org_cert_history_org_time (organizer_ref, occurred_at DESC),
    CONSTRAINT fk_org_cert_history_organizer
      FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref),
    CONSTRAINT fk_org_cert_history_audit
      FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;

ALTER TABLE food_market
    ADD COLUMN slice1_display_name VARCHAR(200) NULL,
    ADD COLUMN slice1_category_code VARCHAR(32) NULL,
    ADD COLUMN slice1_region_code VARCHAR(64) NULL,
    ADD COLUMN slice1_venue_summary VARCHAR(500) NULL,
    ADD COLUMN slice1_planned_start_at DATETIME(6) NULL,
    ADD COLUMN slice1_planned_end_at DATETIME(6) NULL,
    ADD COLUMN slice1_fact_started_at DATETIME(6) NULL,
    ADD COLUMN slice1_fact_ended_at DATETIME(6) NULL,
    ADD COLUMN slice1_lifecycle_status VARCHAR(32) NULL,
    ADD COLUMN slice1_application_status VARCHAR(16) NULL,
    ADD COLUMN slice1_public_status VARCHAR(16) NULL,
    ADD COLUMN slice1_demo_data_flag TINYINT(1) NULL,
    ADD COLUMN slice1_market_version BIGINT UNSIGNED NULL,
    ADD COLUMN slice1_created_by_account_ref VARCHAR(64) NULL,
    ADD COLUMN slice1_created_at DATETIME(6) NULL,
    ADD COLUMN slice1_updated_at DATETIME(6) NULL,
    ADD CONSTRAINT chk_food_market_slice1_lifecycle CHECK (
      slice1_lifecycle_status IS NULL OR slice1_lifecycle_status IN
      ('CREATED_NOT_OPEN','WAITING_TO_START','STARTED','FACT_ENDED','CANCELED','TERMINATED')
    ),
    ADD CONSTRAINT chk_food_market_slice1_application CHECK (
      slice1_application_status IS NULL OR slice1_application_status IN ('NOT_OPEN','OPEN','STOPPED')
    ),
    ADD CONSTRAINT chk_food_market_slice1_public CHECK (
      slice1_public_status IS NULL OR slice1_public_status IN ('UNPUBLISHED','PUBLISHED','WITHDRAWN')
    ),
    ADD CONSTRAINT chk_food_market_slice1_row_presence CHECK (
      slice1_lifecycle_status IS NULL
      OR (slice1_display_name IS NOT NULL
          AND slice1_category_code IS NOT NULL
          AND slice1_region_code IS NOT NULL
          AND slice1_planned_start_at IS NOT NULL
          AND slice1_planned_end_at IS NOT NULL
          AND slice1_application_status IS NOT NULL
          AND slice1_public_status IS NOT NULL
          AND slice1_demo_data_flag IS NOT NULL
          AND slice1_market_version IS NOT NULL
          AND slice1_created_by_account_ref IS NOT NULL
          AND slice1_created_at IS NOT NULL
          AND slice1_updated_at IS NOT NULL)
    );

CREATE TABLE food_market_application_policy (
    policy_ref VARCHAR(64) NOT NULL,
    market_ref VARCHAR(64) NOT NULL,
    condition_codes JSON NOT NULL,
    material_category_codes JSON NOT NULL,
    policy_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_by_account_ref VARCHAR(64) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (policy_ref),
    UNIQUE KEY uq_market_application_policy_market (market_ref),
    CONSTRAINT chk_market_policy_condition_json CHECK (JSON_VALID(condition_codes)),
    CONSTRAINT chk_market_policy_material_json CHECK (JSON_VALID(material_category_codes)),
    CONSTRAINT fk_market_policy_market
      FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_policy_actor
      FOREIGN KEY (updated_by_account_ref) REFERENCES user_account (account_ref)
) ENGINE=InnoDB;

CREATE TABLE food_market_lifecycle_history (
    history_ref VARCHAR(64) NOT NULL,
    market_ref VARCHAR(64) NOT NULL,
    transition_code VARCHAR(64) NOT NULL,
    from_lifecycle_status VARCHAR(32) NULL,
    to_lifecycle_status VARCHAR(32) NULL,
    from_application_status VARCHAR(16) NULL,
    to_application_status VARCHAR(16) NULL,
    reason_code VARCHAR(64) NULL,
    reason_text VARCHAR(2000) NULL,
    actor_account_ref VARCHAR(64) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    version BIGINT UNSIGNED NOT NULL,
    audit_ref VARCHAR(64) NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_market_lifecycle_history_market_time (market_ref, occurred_at DESC),
    CONSTRAINT fk_market_lifecycle_history_market
      FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_lifecycle_history_audit
      FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;

CREATE TABLE food_market_publication_history (
    history_ref VARCHAR(64) NOT NULL,
    market_ref VARCHAR(64) NOT NULL,
    action_code VARCHAR(32) NOT NULL,
    from_public_status VARCHAR(16) NULL,
    to_public_status VARCHAR(16) NOT NULL,
    reason_code VARCHAR(64) NULL,
    reason_text VARCHAR(2000) NULL,
    actor_account_ref VARCHAR(64) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    audit_ref VARCHAR(64) NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_market_public_history_market_time (market_ref, occurred_at DESC),
    CONSTRAINT fk_market_public_history_market
      FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_public_history_audit
      FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;
```

### 9.4 Flyway 前向迁移顺序

候选迁移文件名为 `V3__slice1_org_market.sql`，但实现前 MUST 以实际 Flyway 当前版本为准；若当前版本不是 Slice 0 冻结后的下一版本，列入迁移前阻断，不擅自重编号。

1. 读取 Flyway schema history、V1/V2 校验和和 `DATABASE.md` 锚点元数据；任一不一致立即停止。
2. 创建组织认证新表和索引；创建失败停止，不执行后续对象。
3. 以前向 `ALTER TABLE food_market` 增加 Slice 1 列和约束；不修改/重写历史迁移，不删除或重命名列。
4. 创建申请策略和两类历史表；不写入业务演示行，不新增角色、tenant、Outbox/MQ 或同义父表。
5. 对既有 `food_market` 锚点全部按“仅范围锚点”处理；Slice 1 新字段保持 NULL，不回填 `CREATED_NOT_OPEN`、`UNPUBLISHED`、`NOT_OPEN` 或事实时间。Slice 1 列表、详情和命令只接受通过 Slice 1 正式创建且 `lifecycleStatus` 非 NULL 的业务市集，不提供 legacy-adopt API。
6. 迁移完成后执行真实 MySQL 元数据、FK、CHECK `ENFORCED`、唯一性和 `EXPLAIN` 核验；迁移失败必须停止，不执行破坏性 clean。
7. 不提供 down migration；错误以新的前向修复迁移处理，避免删除认证、公开和审计历史。

## 10. OpenAPI 3.1 候选合同（C）

本节给出 Slice 1 新增的完整路径集合。Slice 0 已冻结路径必须原样合并，不得被本 YAML 覆盖；`/audit/all` 及 Slice 2—5 路径不在本包。

### 10.1 HTTP 共通合同

- 私有路径使用 Slice 0 `bearerAuth`；服务端从 Access `sid` 回源 MySQL 解析账户、角色、组织和活动范围。
- Slice 1 安全重试写操作必须带 `Idempotency-Key`；Refresh/Logout 的 Cookie/CSRF 规则不在本包重新定义。
- 私有隐藏对象、跨租户对象和随机不存在对象统一 `404 FORBIDDEN_OR_NOT_FOUND`；`422` 只表示对象可见但业务前置不满足。
- 除材料原件 GET 等明确不适合 JSON 包络的二进制/流式端点外，成功和失败 JSON 统一使用 `Result<T>`，字段严格为 `code: Integer`、`msg: String`、`data: T`；成功体 `code` 固定为 `200`，失败体为整数 `code`、中性 `msg`、`data: null`。实际 HTTP 状态仍按业务合同使用，不得统一改为 HTTP 200。材料原件 GET 以受审计的二进制响应返回。所有成功、失败和特殊响应均带响应头 `X-Request-Id`，请求标识进入 MDC/日志，响应体不得包含 `requestId`；不返回 SQL、堆栈、内部主键、Token、文件物理地址或跨租户信息。
- 四个认证提交操作的 `multipart/form-data` 变体在同一业务授权和事务边界内上传材料对象；初始仅接受 PDF/JPEG/PNG，单文件最大 10 MiB，服务端必须校验声明 MIME、magic bytes、实际大小和 SHA-256。JSON 变体只能引用服务端已登记的 `objectRef`，客户端不能提交或覆盖对象元数据。
- 材料原件读取只允许组织认证业务授权范围内的 `ORGANIZER_ADMIN` 或平台治理授权；`ORGANIZER_STAFF` 永不获得原件读取权。读取前必须形成文件访问审计，审计不可写时不得向调用方流式返回字节；响应不返回预签名 URL 或任何物理地址。
- 2026-08-19 统一包络与分页变更是 `BACKEND_API_FREEZE` 前经正式变更控制的显式例外；本次正式批准并冻结后，新合同成为后续实现基线。同一版本现在恢复 additive-only：客户端 MUST 忽略未知响应字段，服务端 MUST NOT 静默删除冻结字段。本例外不得推广为今后任意同版本 breaking change。
- 分页查询统一使用 `pageNum`、`pageSize`，默认值分别为 1、10，`pageSize` 最大 100；`page[after]`、`page[size]` 和游标分页退出当前正式合同，不提供新旧双合同。分页结果必须使用资源专属业务 `XxxListVO`，字段固定为 `records`、`total`、`pageNum`、`pageSize`、`pages`，不得暴露框架分页对象或建立通用分页包络。
- API 追踪固定为：组织认证提交=`FR-ORG-01`，人工审核/补正/结论=`FR-ORG-02`，正常更新=`FR-ORG-03`，失效及 W1—W6 治理=`FR-ORG-04`/`FR-MARKET-05`，重新认证=`FR-ORG-05`，平台治理视图=`FR-ORG-06`；市集准备/创建/编辑=`FR-MARKET-01`，申请窗口=`FR-MARKET-02`，待开始/开始/事实结束=`FR-MARKET-03`，取消/终止=`FR-MARKET-04`。公开发布/撤回和公共浏览只追踪 `PUBLIC-MGMT-01/03`、`PUB-01/02` Slice 1 基础。

### 10.2 2026-08-19 正式批准/冻结：OpenAPI 替换合同

本节状态为 `FORMALLY_APPROVED_AND_FROZEN`，规定后续实际 OpenAPI 的正式替换目标；不表示实际 OpenAPI 已变更或验证通过：

1. 常规 JSON 响应组件统一为 `Result<T>`；字段只允许 `code`、`msg`、`data`。`Result.success()`/`Result.success(data)` 的体内成功码为 200。
2. 错误由 `BusinessException`、`ErrorCode`、`GlobalExceptionHandler` 统一转换。整数错误码采用六位 `HHHSSS`：前三位必须等于实际 HTTP 错误状态，后三位是该状态类别内永久稳定且不得复用的语义序号；`ErrorCode` 至少包含 `Integer code`、`HttpStatus httpStatus`、`String defaultMsg`。
3. 既有 `FORBIDDEN_OR_NOT_FOUND`、`CONCURRENCY_CONFLICT` 等字符串错误标识作为迁移注册表、日志和审计语义保留，实施前必须逐项映射稳定整数码，不得临时散落数字。
4. 每个成功、失败、二进制和流式响应都必须声明 `X-Request-Id` 响应头；JSON schema 和 example 中不得出现正文 `requestId`、`message`、`fieldErrors`、`details`。
5. 所有分页操作把查询参数替换为 `pageNum`、`pageSize`，默认 1/10、最大 100；每个端点使用资源专属列表 VO，包含 `records`、`total`、`pageNum`、`pageSize`、`pages`。禁止 `Envelope`、`PageDTO`、`PageVO`、`PageResult`、`CommonPage` 和框架分页类型进入对外 schema。
6. PageHelper 只负责实现层数据库分页；同一查询禁止再使用 MyBatis-Plus `PaginationInnerInterceptor`。这不改变 Slice 1 既有查询过滤、排序、可见性和业务字段。
7. 本轮不修改 `backend/src/main/resources/openapi/**`；后续必须按新正式合同同步全部受影响路径、组件、示例和错误响应，并重新验证既有 `21` paths / `24` operations / `24` unique operationIds / `0` unresolved refs 等结构门禁。

### 10.3 OLD_FORMAL_BASELINE：OpenAPI 文档（历史保留）

以下 YAML 保留 2026-08-18 正式批准时的合同证据。其中旧 `Envelope`、正文 `requestId`、`message` 和游标参数与 10.2 冲突的部分，仅作历史留存，不得作为新候选获批后的实现依据。

```yaml
openapi: 3.1.0
info:
  title: Food Market Platform - Stage 4 Slice 1 Candidate API
  version: 0.2.0-candidate
  description: >-
    Candidate additive contract for organizer certification, food-market lifecycle,
    and the Slice 1 activity-period public baseline. Slice 0 paths remain frozen.
servers:
  - url: /api/v1
tags:
  - name: OrganizerCertification
  - name: Markets
  - name: PublicMarkets
paths:
  /organizers:
    get:
      tags: [OrganizerCertification]
      operationId: listOrganizerCertificationGovernance
      security: [{ bearerAuth: [] }]
      parameters:
        - $ref: '#/components/parameters/CertificationEffectStatus'
        - $ref: '#/components/parameters/ProcessKind'
        - $ref: '#/components/parameters/ProcessStatus'
        - $ref: '#/components/parameters/PageSize'
        - $ref: '#/components/parameters/PageAfter'
      responses:
        '200': { description: Platform-governance organizer certification list, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerListEnvelope' } } } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '403': { $ref: '#/components/responses/ForbiddenOrNotFound' }
  /organizers/{organizerRef}/certification:
    parameters:
      - $ref: '#/components/parameters/OrganizerRef'
    get:
      tags: [OrganizerCertification]
      operationId: getOrganizerCertification
      security: [{ bearerAuth: [] }]
      responses:
        '200': { description: Current organizer certification, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
    post:
      tags: [OrganizerCertification]
      operationId: submitOrganizerCertificationFirst
      security: [{ bearerAuth: [] }]
      parameters:
        - $ref: '#/components/parameters/IdempotencyKey'
      requestBody:
        required: true
        content:
          application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationSubmissionRequest' } }
          multipart/form-data: { schema: { $ref: '#/components/schemas/OrganizerCertificationMultipartSubmissionRequest' } }
      responses:
        '201': { description: First submission accepted, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/history:
    parameters:
      - $ref: '#/components/parameters/OrganizerRef'
      - $ref: '#/components/parameters/PageSize'
      - $ref: '#/components/parameters/PageAfter'
    get:
      tags: [OrganizerCertification]
      operationId: listOrganizerCertificationHistory
      security: [{ bearerAuth: [] }]
      responses:
        '200': { description: Resource-limited history, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerHistoryEnvelope' } } } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
  /organizers/{organizerRef}/certification/corrections:
    parameters: [{ $ref: '#/components/parameters/OrganizerRef' }]
    post:
      tags: [OrganizerCertification]
      operationId: submitOrganizerCertificationCorrection
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content:
          application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationSubmissionRequest' } }
          multipart/form-data: { schema: { $ref: '#/components/schemas/OrganizerCertificationMultipartSubmissionRequest' } }
      responses:
        '200': { description: Correction accepted, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/updates:
    parameters: [{ $ref: '#/components/parameters/OrganizerRef' }]
    post:
      tags: [OrganizerCertification]
      operationId: submitOrganizerCertificationNormalUpdate
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content:
          application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationSubmissionRequest' } }
          multipart/form-data: { schema: { $ref: '#/components/schemas/OrganizerCertificationMultipartSubmissionRequest' } }
      responses:
        '202': { description: Normal update is under review while current valid certification remains effective, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/reauthentication:
    parameters: [{ $ref: '#/components/parameters/OrganizerRef' }]
    post:
      tags: [OrganizerCertification]
      operationId: submitOrganizerCertificationReauthentication
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content:
          application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationSubmissionRequest' } }
          multipart/form-data: { schema: { $ref: '#/components/schemas/OrganizerCertificationMultipartSubmissionRequest' } }
      responses:
        '202': { description: Reauthentication is under review, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/decision:
    parameters: [{ $ref: '#/components/parameters/OrganizerRef' }]
    post:
      tags: [OrganizerCertification]
      operationId: decideOrganizerCertification
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationDecisionRequest' } } }
      responses:
        '200': { description: Human correction decision or final conclusion, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/invalidation:
    parameters: [{ $ref: '#/components/parameters/OrganizerRef' }]
    post:
      tags: [OrganizerCertification]
      operationId: invalidateOrganizerCertification
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationInvalidationRequest' } } }
      responses:
        '200': { description: Invalidation recorded, content: { application/json: { schema: { $ref: '#/components/schemas/OrganizerCertificationEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /organizers/{organizerRef}/certification/materials/{materialRef}:
    parameters:
      - $ref: '#/components/parameters/OrganizerRef'
      - $ref: '#/components/parameters/MaterialRef'
    get:
      tags: [OrganizerCertification]
      operationId: getOrganizerCertificationMaterialObject
      security: [{ bearerAuth: [] }]
      responses:
        '200':
          description: Authorized original material bytes; access is audited before streaming and no physical object URL is returned.
          headers:
            X-Request-Id: { schema: { type: string } }
          content:
            application/pdf: { schema: { type: string, format: binary } }
            image/jpeg: { schema: { type: string, format: binary } }
            image/png: { schema: { type: string, format: binary } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '503': { $ref: '#/components/responses/MaterialObjectUnavailable' }
  /markets:
    get:
      tags: [Markets]
      operationId: listMarkets
      security: [{ bearerAuth: [] }]
      parameters:
        - $ref: '#/components/parameters/LifecycleStatus'
        - $ref: '#/components/parameters/ApplicationStatus'
        - $ref: '#/components/parameters/PageSize'
        - $ref: '#/components/parameters/PageAfter'
      responses:
        '200': { description: Tenant-scoped market list, content: { application/json: { schema: { $ref: '#/components/schemas/MarketListEnvelope' } } } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
    post:
      tags: [Markets]
      operationId: createMarket
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content: { application/json: { schema: { $ref: '#/components/schemas/CreateMarketRequest' } } }
      responses:
        '201': { description: Created but not open or public, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    get:
      tags: [Markets]
      operationId: getMarket
      security: [{ bearerAuth: [] }]
      responses:
        '200': { description: Tenant-scoped market detail, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
    patch:
      tags: [Markets]
      operationId: updateMarketConfiguration
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody:
        required: true
        content: { application/json: { schema: { $ref: '#/components/schemas/UpdateMarketRequest' } } }
      responses:
        '200': { description: Updated market configuration, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/application-open:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: openMarketApplication
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Application window opened, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/application-stop:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: stopMarketApplication
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Application window stopped, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/ready-to-start:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: markMarketReadyToStart
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Market moved to WAITING_TO_START by an explicit human command, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/start:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: startMarketFact
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Market fact started, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/fact-end:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: endMarketFact
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Market fact ended, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/cancel:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: cancelMarketBeforeStart
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Market canceled, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/terminate:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: terminateStartedMarket
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketCommandRequest' } } } }
      responses:
        '200': { description: Market terminated, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /markets/{marketRef}/publication:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    post:
      tags: [Markets]
      operationId: changeMarketPublication
      security: [{ bearerAuth: [] }]
      parameters: [{ $ref: '#/components/parameters/IdempotencyKey' }]
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/MarketPublicationRequest' } } } }
      responses:
        '200': { description: Publication changed, content: { application/json: { schema: { $ref: '#/components/schemas/MarketEnvelope' } } } }
        '400': { $ref: '#/components/responses/ValidationFailed' }
        '401': { $ref: '#/components/responses/Unauthenticated' }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
        '409': { $ref: '#/components/responses/Conflict' }
        '422': { $ref: '#/components/responses/BusinessPreconditionFailed' }
        '503': { $ref: '#/components/responses/RequiredTodoUnavailable' }
  /public/markets:
    get:
      tags: [PublicMarkets]
      operationId: listPublicMarkets
      security: []
      parameters:
        - $ref: '#/components/parameters/PageSize'
        - $ref: '#/components/parameters/PageAfter'
      responses:
        '200': { description: Publicly published Slice 1 markets, content: { application/json: { schema: { $ref: '#/components/schemas/PublicMarketListEnvelope' } } } }
  /public/markets/{marketRef}:
    parameters: [{ $ref: '#/components/parameters/MarketRef' }]
    get:
      tags: [PublicMarkets]
      operationId: getPublicMarket
      security: []
      responses:
        '200': { description: Public market projection, content: { application/json: { schema: { $ref: '#/components/schemas/PublicMarketEnvelope' } } } }
        '404': { $ref: '#/components/responses/ForbiddenOrNotFound' }
components:
  securitySchemes:
    bearerAuth:
      type: http
      scheme: bearer
      bearerFormat: JWT
  parameters:
    OrganizerRef:
      name: organizerRef
      in: path
      required: true
      schema: { type: string, pattern: '^org_[0-9a-f]{32}$' }
    MarketRef:
      name: marketRef
      in: path
      required: true
      schema: { type: string, pattern: '^mkt_[0-9a-f]{32}$' }
    MaterialRef:
      name: materialRef
      in: path
      required: true
      schema: { type: string, pattern: '^mat_[0-9a-f]{32}$' }
    IdempotencyKey:
      name: Idempotency-Key
      in: header
      required: true
      schema: { type: string, minLength: 1, maxLength: 128 }
    PageSize:
      name: "page[size]"
      in: query
      required: false
      schema: { type: integer, minimum: 1, maximum: 100, default: 20 }
    PageAfter:
      name: "page[after]"
      in: query
      required: false
      schema: { type: string, maxLength: 512 }
    LifecycleStatus:
      name: lifecycleStatus
      in: query
      required: false
      schema: { type: string, enum: [CREATED_NOT_OPEN, WAITING_TO_START, STARTED, FACT_ENDED, CANCELED, TERMINATED] }
    ApplicationStatus:
      name: applicationStatus
      in: query
      required: false
      schema: { type: string, enum: [NOT_OPEN, OPEN, STOPPED] }
    CertificationEffectStatus:
      name: certificationStatus
      in: query
      required: false
      schema: { type: string, enum: [NOT_SUBMITTED, APPROVED_VALID, REJECTED, INVALIDATED] }
    ProcessKind:
      name: processKind
      in: query
      required: false
      schema: { type: string, enum: [FIRST, CORRECTION, NORMAL_UPDATE, REAUTHENTICATION] }
    ProcessStatus:
      name: processStatus
      in: query
      required: false
      schema: { type: string, enum: [IN_REVIEW, CORRECTION_REQUIRED, CLOSED] }
  schemas:
    MaterialSubmission:
      type: object
      required: [materialCode]
      additionalProperties: false
      properties:
        materialCode: { type: string, enum: [MAT-ORG-001, MAT-ORG-002, MAT-ORG-003] }
        objectRef: { type: string, maxLength: 256, description: Server-issued private object reference returned by the multipart submission or material metadata contract. }
        structuredFacts: { type: object, additionalProperties: { type: string }, maxProperties: 100, description: Only the closed §5.3.1 registry keys applicable to the materialCode; unknown and inapplicable keys are rejected. }
        materialVersion: { type: integer, minimum: 1 }
    OrganizerCertificationSubmissionRequest:
      type: object
      required: [expectedVersion, materials]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        materials: { type: array, minItems: 1, maxItems: 3, items: { $ref: '#/components/schemas/MaterialSubmission' } }
        correctionNote: { type: string, maxLength: 2000 }
        sourceCaseRef: { type: string, pattern: '^case_[0-9a-f]{32}$' }
    OrganizerCertificationMultipartSubmissionRequest:
      type: object
      required: [expectedVersion, materials]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        materials:
          type: array
          minItems: 1
          maxItems: 3
          description: Each item uploads one PDF/JPEG/PNG object; the server validates MIME, magic bytes, size and SHA-256 before recording metadata.
          items:
            type: object
            required: [materialCode, file]
            additionalProperties: false
            properties:
              materialCode: { type: string, enum: [MAT-ORG-001, MAT-ORG-002, MAT-ORG-003] }
              materialVersion: { type: integer, minimum: 1 }
              file: { type: string, format: binary, description: 'Maximum 10 MiB; accepted MIME and magic bytes are application/pdf, image/jpeg, image/png.' }
              structuredFactsJson: { type: string, maxLength: 20000, description: Optional JSON object constrained by the closed §5.3.1 registry; unknown and inapplicable keys are rejected, and duplicate JSON member names are rejected. }
        correctionNote: { type: string, maxLength: 2000 }
        sourceCaseRef: { type: string, pattern: '^case_[0-9a-f]{32}$' }
    OrganizerCertificationDecisionRequest:
      type: object
      required: [caseRef, expectedVersion, decisionCode, reason]
      additionalProperties: false
      properties:
        caseRef: { type: string, pattern: '^case_[0-9a-f]{32}$' }
        expectedVersion: { type: integer, minimum: 0 }
        decisionCode: { type: string, enum: [CORRECTION_REQUIRED, APPROVED, REJECTED] }
        reason: { type: string, minLength: 1, maxLength: 2000, description: Required human reason; for CORRECTION_REQUIRED this is the correction reason. }
        validFrom: { type: string, format: date-time, description: Only for APPROVED; omitted for CORRECTION_REQUIRED and REJECTED. }
        validUntil: { type: string, format: date-time, description: Only for APPROVED when formally supported; omitted for CORRECTION_REQUIRED and REJECTED. }
    OrganizerCertificationInvalidationRequest:
      type: object
      required: [expectedVersion, reasonCode, reason]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        reasonCode: { type: string, enum: [EXPIRED, INVALIDATED, WITHDRAWN, REVOKED, SUBSTANTIVE_CHANGE] }
        reason: { type: string, minLength: 1, maxLength: 2000 }
        occurredAt: { type: string, format: date-time }
    OrganizerCertification:
      type: object
      required: [organizerRef, currentEffectStatus, version]
      additionalProperties: false
      properties:
        organizerRef: { type: string, pattern: '^org_[0-9a-f]{32}$' }
        currentEffectStatus: { type: string, enum: [NOT_SUBMITTED, APPROVED_VALID, REJECTED, INVALIDATED] }
        currentCertificationRef: { type: [string, 'null'] }
        currentCaseRef: { type: [string, 'null'] }
        currentValidFrom: { type: [string, 'null'], format: date-time }
        currentValidUntil: { type: [string, 'null'], format: date-time }
        processKind: { type: [string, 'null'], enum: [FIRST, CORRECTION, NORMAL_UPDATE, REAUTHENTICATION, null] }
        processStatus: { type: [string, 'null'], enum: [IN_REVIEW, CORRECTION_REQUIRED, CLOSED, null] }
        materials: { type: array, items: { $ref: '#/components/schemas/MaterialMetadata' } }
        version: { type: integer, minimum: 0 }
        demoData: { type: boolean }
    MaterialMetadata:
      type: object
      required: [materialRef, caseRef, materialCode, objectRef, sha256, mime, sizeBytes]
      additionalProperties: false
      properties:
        materialRef: { type: string, pattern: '^mat_[0-9a-f]{32}$' }
        caseRef: { type: string, pattern: '^case_[0-9a-f]{32}$' }
        materialCode: { type: string, enum: [MAT-ORG-001, MAT-ORG-002, MAT-ORG-003] }
        objectRef: { type: string, maxLength: 256, description: Opaque private object reference; never a URL. }
        sha256: { type: string, pattern: '^[0-9a-fA-F]{64}$' }
        mime: { type: string, enum: [application/pdf, image/jpeg, image/png] }
        sizeBytes: { type: integer, minimum: 1, maximum: 10485760 }
    CertificationHistoryEntry:
      type: object
      required: [historyRef, organizerRef, toEffectStatus, reasonCode, occurredAt]
      properties:
        historyRef: { type: string }
        organizerRef: { type: string }
        caseRef: { type: [string, 'null'] }
        fromEffectStatus: { type: [string, 'null'], enum: [NOT_SUBMITTED, APPROVED_VALID, REJECTED, INVALIDATED, null] }
        toEffectStatus: { type: string, enum: [NOT_SUBMITTED, APPROVED_VALID, REJECTED, INVALIDATED] }
        reasonCode: { type: string }
        reason: { type: [string, 'null'] }
        occurredAt: { type: string, format: date-time }
        auditRef: { type: string }
    CreateMarketRequest:
      type: object
      required: [displayName, categoryCode, regionCode, plannedStartAt, plannedEndAt, applicationPolicy]
      additionalProperties: false
      properties:
        displayName: { type: string, minLength: 1, maxLength: 200 }
        categoryCode: { type: string, enum: [FOOD_MARKET] }
        regionCode: { type: string, enum: [JINHUA_JINDONG] }
        venueSummary: { type: string, maxLength: 500 }
        plannedStartAt: { type: string, format: date-time }
        plannedEndAt: { type: string, format: date-time }
        applicationPolicy: { $ref: '#/components/schemas/MarketApplicationPolicy' }
    UpdateMarketRequest:
      type: object
      required: [expectedVersion]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        displayName: { type: string, minLength: 1, maxLength: 200 }
        venueSummary: { type: string, maxLength: 500 }
        plannedStartAt: { type: string, format: date-time }
        plannedEndAt: { type: string, format: date-time }
        applicationPolicy: { $ref: '#/components/schemas/MarketApplicationPolicy' }
    MarketApplicationPolicy:
      type: object
      required: [conditionCodes, materialCategoryCodes]
      additionalProperties: false
      properties:
        conditionCodes: { type: array, maxItems: 50, items: { type: string, pattern: '^[A-Z0-9_.-]{1,64}$' } }
        materialCategoryCodes: { type: array, maxItems: 50, items: { type: string, pattern: '^MAT-[A-Z0-9]+-[0-9]{3}$' } }
    MarketCommandRequest:
      type: object
      required: [expectedVersion, reason]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        reason: { type: string, minLength: 1, maxLength: 2000 }
        occurredAt: { type: string, format: date-time }
    MarketPublicationRequest:
      type: object
      required: [expectedVersion, action]
      additionalProperties: false
      properties:
        expectedVersion: { type: integer, minimum: 0 }
        action: { type: string, enum: [PUBLISH, WITHDRAW] }
        reason: { type: string, maxLength: 2000 }
    Market:
      type: object
      required: [marketRef, organizerRef, lifecycleStatus, applicationStatus, publicStatus, marketVersion]
      properties:
        marketRef: { type: string, pattern: '^mkt_[0-9a-f]{32}$' }
        organizerRef: { type: string, pattern: '^org_[0-9a-f]{32}$' }
        displayName: { type: string }
        categoryCode: { type: string }
        regionCode: { type: string }
        venueSummary: { type: [string, 'null'] }
        plannedStartAt: { type: [string, 'null'], format: date-time }
        plannedEndAt: { type: [string, 'null'], format: date-time }
        factStartedAt: { type: [string, 'null'], format: date-time }
        factEndedAt: { type: [string, 'null'], format: date-time }
        lifecycleStatus: { type: string }
        applicationStatus: { type: string }
        publicStatus: { type: string }
        demoDataFlag: { type: boolean }
        marketVersion: { type: integer, minimum: 0 }
        reviewerAssignmentStatus: { type: string }
        applicationPolicy: { $ref: '#/components/schemas/MarketApplicationPolicy' }
    PublicMarket:
      type: object
      required: [marketRef, displayName, categoryCode, regionCode, venueSummary, plannedStartAt, plannedEndAt, demoDataFlag]
      additionalProperties: false
      properties:
        marketRef: { type: string, pattern: '^mkt_[0-9a-f]{32}$' }
        displayName: { type: string }
        categoryCode: { type: string }
        regionCode: { type: string }
        venueSummary: { type: [string, 'null'] }
        plannedStartAt: { type: [string, 'null'], format: date-time }
        plannedEndAt: { type: [string, 'null'], format: date-time }
        demoDataFlag: { type: boolean }
    OrganizerCertificationEnvelope:
      type: object
      required: [data, requestId]
      properties:
        data: { $ref: '#/components/schemas/OrganizerCertification' }
        requestId: { type: string }
    OrganizerHistoryEnvelope:
      type: object
      required: [data, page, requestId]
      properties:
        data: { type: array, items: { $ref: '#/components/schemas/CertificationHistoryEntry' } }
        page: { $ref: '#/components/schemas/Page' }
        requestId: { type: string }
    OrganizerListEnvelope:
      type: object
      required: [data, page, requestId]
      properties:
        data: { type: array, items: { $ref: '#/components/schemas/OrganizerCertification' } }
        page: { $ref: '#/components/schemas/Page' }
        requestId: { type: string }
    MarketEnvelope:
      type: object
      required: [data, requestId]
      properties:
        data: { $ref: '#/components/schemas/Market' }
        requestId: { type: string }
    MarketListEnvelope:
      type: object
      required: [data, page, requestId]
      properties:
        data: { type: array, items: { $ref: '#/components/schemas/Market' } }
        page: { $ref: '#/components/schemas/Page' }
        requestId: { type: string }
    PublicMarketEnvelope:
      type: object
      required: [data, requestId]
      properties:
        data: { $ref: '#/components/schemas/PublicMarket' }
        requestId: { type: string }
    PublicMarketListEnvelope:
      type: object
      required: [data, page, requestId]
      properties:
        data: { type: array, items: { $ref: '#/components/schemas/PublicMarket' } }
        page: { $ref: '#/components/schemas/Page' }
        requestId: { type: string }
    Page:
      type: object
      required: [size, nextAfter]
      properties:
        size: { type: integer, minimum: 0, maximum: 100 }
        nextAfter: { type: [string, 'null'] }
    ErrorEnvelope:
      type: object
      required: [code, message, requestId]
      properties:
        code: { type: string }
        message: { type: string }
        requestId: { type: string }
  responses:
    ValidationFailed:
      description: Invalid request shape or field value
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    Unauthenticated:
      description: Missing or invalid Access token
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    ForbiddenOrNotFound:
      description: Hidden, cross-tenant, or nonexistent resource
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    Conflict:
      description: Idempotency conflict, duplicate current case, or optimistic concurrency conflict
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    BusinessPreconditionFailed:
      description: Visible resource but formal business precondition is not met
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    RequiredTodoUnavailable:
      description: Required transaction-local todo could not be written; business transaction rolled back
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
    MaterialObjectUnavailable:
      description: Private MinIO/S3 object or mandatory material-access audit is unavailable; bytes are not streamed
      content: { application/json: { schema: { $ref: '#/components/schemas/ErrorEnvelope' } } }
```

### 10.4 OpenAPI 候选自检要求

- YAML 解析必须通过；所有路径的 `operationId` 唯一；所有 `$ref` 可解析；分页参数必须为 `pageNum`、`pageSize` 并满足默认 1/10、`pageSize` 最大 100 的约束。
- 写操作逐项检查 `Idempotency-Key`、`security`、`expectedVersion` 和错误码；所有成功、失败、二进制及流式响应检查 `X-Request-Id` response header，普通 JSON schema/example 不得包含 body `requestId`。
- 公共路径必须显式 `security: []`，私有路径不得无意降级为匿名。
- OpenAPI 只能新增 Slice 1 paths，不能覆盖 Slice 0 paths 或扩大 `Scope`。
- 当前候选静态计数为 `21` 个 Slice 1 paths、`24` 个唯一 operations、`0` 个未解析本地 `$ref`；其中 `/markets/{marketRef}/ready-to-start` 可达 `WAITING_TO_START`，四个认证提交操作同时提供受权限控制的 multipart 材料对象上传，原件读取为独立的审计 GET。

## 11. NOTICE / TODO / AUDIT / TENANT 集成合同（D）

### 11.1 TENANT 和权限

1. API 不接受 `tenantId`、`organizerRef` 自报组织、客户端角色、活动责任人或 `newStatus` 作为裁决输入；组织范围由当前 Access `sid`、MySQL `organizer` 锚点、成员关系和授权事实解析。
2. ORG 组织管理员只能访问自身组织；平台管理员按 Slice 0 平台治理范围查看；工作人员只可在既有授权范围查看最小业务状态，不可查看组织认证原件、材料对象、提交/补正内容或人工结论；其他角色中性 404。
3. MARKET 的私有查询必须经过 `organizer_ref` 解析和当前成员/活动授权；列表、计数、分页、错误和排序全部在租户范围内执行。
4. PUBLIC 查询只读取 `public_status=PUBLISHED`，不经过私有租户授权，但只可返回八字段 public allowlist，不得返回 `applicationStatus`、内部 `publicStatus` 或时间/责任/审核/审计内部字段。

### 11.2 AUDIT

每个关键动作 MUST 在业务事实同一事务内追加 Slice 0 `audit_log`：

- 认证：提交、补正要求、人工通过/拒绝、正常更新、失效、重新认证、组织恢复。
- 市集：创建、策略更新、申请开放/停止、待开始、开始、事实结束、取消、终止、发布/撤回。
- 材料：对象上传校验结果、对象绑定认证案件、原件预览/下载访问；文件访问审计至少记录操作者、`organizerRef`、`materialRef`、`objectRef`、结果和 `requestId`，不得记录文件原文。
- 审计内容：`actorAccountRef`、当时角色快照、目标外部引用、组织/活动范围、前后版本/状态、结果、原因、`requestId`、时间；不得记录密码、Token、Cookie、真实材料原文或跨租户敏感详情。
- 拒绝、冲突和中性 404 按 Slice 0 认证/安全审计规则保留必要事件，但不能借审计响应泄露目标。

### 11.3 TODO 和 NOTICE

- 需要人工接手的认证提交/补正/失效/恢复、组织失效六时间窗、责任缺位和市集高影响状态转换，按正式责任规则创建关键 `todo_item`；来源事件必须唯一。
- 关键 `todo_item` 与业务事实、审计在同一个事务内写入；写入失败返回 `503 REQUIRED_TODO_UNAVAILABLE` 并整体回滚。
- 提交成功后，通知服务异步/独立处理。通知失败不回滚已提交业务事实、审计或关键待办；失败类别单独记录并可重试。
- 通知正文只使用当前最小必要信息；不发送材料原件、认证敏感字段、其他租户数据或游客不应见的内部原因。

## 12. 异常分类和恢复合同（D）

| 类别 | 例子 | HTTP/事务结果 | 恢复 |
|---|---|---|---|
| `INPUT_VALIDATION` | 格式、长度、时间顺序、材料代码、未知字段 | `400`；不写业务事实 | 修正请求后重试。 |
| `AUTHENTICATION` | Access 缺失、无效、账户会话撤销 | `401`；不进入业务 Mapper | 重新登录；不泄露目标。 |
| `AUTHORIZATION_OR_HIDDEN` | 跨租户、角色不符、责任缺位导致隐藏 | `403/404` 按 Slice 0；不写成功事实 | 由有权主体在合法范围操作。 |
| `BUSINESS_PRECONDITION` | 组织无效、状态转换不允许、活动范围不符 | `422`；事务回滚 | 进入补正、人工治理或正式下一状态。 |
| `CONCURRENCY` | 版本过期、双人工结论、双状态转换 | `409`；不写第二事实 | 重新读取最新事实，由操作者确认后重试。 |
| `IDEMPOTENCY` | 同 key 异语义、重复当前案件 | `409`；不写第二事实 | 使用原 key 原语义回放，或换 key 形成合法新动作。 |
| `DATABASE_REQUIRED_DEPENDENCY` | FK/唯一/CHECK/事务内审计/关键待办失败 | `503` 或受控系统错误；整体回滚 | 修复数据库/依赖后原 key 可安全重试。 |
| `NOTICE_BEST_EFFORT` | 提交后通知发送失败 | 原业务响应成功；不回滚业务 | 记录失败并独立重试；不得重复成功业务写入。 |
| `MATERIAL_OBJECT` | `objectRef` 不存在、未授权、MIME/magic bytes/size/SHA-256 校验失败或对象服务异常 | 当前案件不形成可确认事实；`400/422/503` 依具体错误 | 人工补正或等待对象服务；不得把缺失或校验失败对象当通过。 |
| `MATERIAL_ACCESS_AUDIT` | 原件读取前文件访问审计不可写 | `503 MATERIAL_ACCESS_AUDIT_UNAVAILABLE`；不返回文件字节 | 修复审计依赖后按原 GET 重试；不得绕过审计直接读取。 |
| `PUBLIC_PROJECTION` | 公共投影字段缺失、脏数据、撤回竞态 | 不返回私有字段；可安全 404/503 | 纠正原市集事实/公开状态，不从私有 DTO 降级输出。 |

## 13. 参考算法（语言无关）

### 13.1 组织首次提交/补正/更新/重新认证

```text
function submit_organizer_case(context, organizer_ref, kind, request, idempotency_key):
  require context.is_authenticated
  require idempotency_key is present
  scope = ScopeGuard.resolve(context, organizer_ref)
  if scope is hidden: return neutral_404
  begin transaction
    replay = IdempotencyStore.lookup(context.account_ref, method, path, idempotency_key)
    if replay exists:
      if replay.request_hash != hash(request): rollback; return IDEMPOTENCY_KEY_CONFLICT
      commit; return replay.response with Idempotency-Replayed=true
    lock organizer_ref and organizer_certification_current
    current = load current fact
    validate_kind_and_current_state(current, kind)
    validate_material_codes(request.materials, only=[MAT-ORG-001, MAT-ORG-002, MAT-ORG-003])
    case = append_case(organizer_ref, kind, request, context.account_ref)
    append_material_versions(case, request.materials)
    validate_material_objects(request.materials, allowed_mime=[PDF,JPEG,PNG], max_size=10485760,
                              require_magic_bytes=true, require_sha256=true)
    if kind == NORMAL_UPDATE and current.current_effect_status == APPROVED_VALID:
      keep current.current_effect_status == APPROVED_VALID
      set current.process_kind = NORMAL_UPDATE
      set current.process_status = IN_REVIEW
    else if kind == REAUTHENTICATION:
      require current.current_effect_status in [NOT_SUBMITTED, REJECTED, INVALIDATED]
      keep current.current_effect_status
      set current.process_kind = REAUTHENTICATION
      set current.process_status = IN_REVIEW
    else:
      keep current.current_effect_status
      set current.process_kind = kind
      set current.process_status = IN_REVIEW
    increment current.version
    append domain history
    write_required_audit_and_todo_or_fail
    save idempotency result
  commit
  run_notification_best_effort
  return response
```

### 13.2 平台人工结论和失效

```text
function decide_or_invalidate(context, organizer_ref, request):
  require context.role == PLATFORM_ADMIN
  begin transaction
    lock current and current case
    require request.expected_version == current.version
    require case is open and visible
    if decision:
      validate MAT-ORG-001..003 and formal human evidence
      append immutable decision with reason
      record case.decision_code = request.decision_code
      record case.decision_reason = request.reason
      record case.decided_by_account_ref = context.account_ref
      record case.decided_at = now()
      if request.decision_code == CORRECTION_REQUIRED:
        set case.case_status = CORRECTION_REQUIRED
        set current.process_status = CORRECTION_REQUIRED
        keep current.current_effect_status
        keep current.current_certification_ref
        keep current.current_valid_from
        keep current.current_valid_until
        # non-final review decision; no final certification-effect conclusion
      elif request.decision_code == APPROVED:
        set current.current_effect_status = APPROVED_VALID
        set current.current_certification_ref = case.case_ref
      elif request.decision_code == REJECTED:
        set current.current_effect_status = REJECTED
      else:
        reject unsupported decision_code
    if invalidation:
      append invalidation history with formal reason
      set current.current_effect_status = INVALIDATED
      close or route current process to REAUTHENTICATION according to formal rule
    increment version
    append audit and required todo
    save idempotency result
  commit
  run_notification_best_effort
  return current
```

### 13.3 市集创建和命令

```text
function create_market(context, request, idempotency_key):
  require context.role == ORGANIZER_ADMIN
  organizer_ref = ScopeGuard.current_organizer(context)
  begin transaction
    replay_or_conflict(idempotency_key, request)
    lock organizer anchor and certification current
    require current.current_effect_status == APPROVED_VALID
    validate formal category and JINHUA_JINDONG region
    validate policy codes without creating Slice2 records
    market_ref = random_external_ref("mkt")
    insert food_market with CREATED_NOT_OPEN, NOT_OPEN, UNPUBLISHED
    insert policy, lifecycle history, required audit/todo
    save idempotency result
  commit
  run_notification_best_effort
  return market

function transition_market(context, market_ref, command, operation):
  require context is authenticated and operation is named
  begin transaction
    replay_or_conflict(command.idempotency_key, command)
    lock food_market row
    resolve organizer_ref from locked MySQL row
    require ScopeGuard permits operation
    re-read organizer certification and required Slice0 responsibility
    require command.expected_version == market.market_version
    validate operation against lifecycle/application/public transition table
    update only the named state axis and fact time
    append lifecycle/public history, audit, and required todo
    save idempotency result
  commit
  run_notification_best_effort
  return market
```

### 13.4 公共读取

```text
function list_public_markets(pageNum = 1, pageSize = 10):
  validate pageNum >= 1 and 1 <= pageSize <= 100
  query only food_market where slice1_public_status = PUBLISHED
  select only marketRef, displayName, categoryCode, regionCode, venueSummary,
         plannedStartAt, plannedEndAt, demoDataFlag
  apply fixed public column allowlist; never serialize publicStatus/applicationStatus/publishedAt/updatedAt
  never join organizer certification, members, applications, materials, audit or todos
  apply fixed stable deterministic public projection order
  use PageHelper only as the internal database pagination mechanism
  publicMarketListVO = PublicMarketListVO(records, total, pageNum, pageSize, pages)
  add X-Request-Id response header
  return Result<PublicMarketListVO>.success(publicMarketListVO)
```

## 14. 安全、公开和操作安全合同（D）

### 14.1 不可变安全不变量

1. **租户不变量**：每条私有 Slice 1 读写必须由 MySQL `organizer_ref` 锚点、当前账户上下文和 Slice 0 ScopeGuard 共同通过；客户端 `tenantId`、角色和组织声明不可信。
2. **认证不变量**：创建新市集前必须重新读取组织当前 `currentEffectStatus=APPROVED_VALID`；正常更新进度不能被错误地当作失效，重新认证/失效不能被错误地当作有效。
3. **历史不变量**：认证结论、材料版本、生命周期、公开和审计历史只能追加；更正不得 UPDATE/DELETE 原事实。
4. **公开不变量**：公共查询只能返回 `PUBLISHED` 的固定 projection；任何不在 allowlist 的字段都必须在序列化前删除，而不是依赖前端隐藏。
5. **幂等不变量**：同一作用域同一 key 同一语义只能产生一份业务事实；异语义不得执行。
6. **有界执行**：请求体、文本、数组、JSON 属性、分页、数据库读取和材料对象引用都必须有大小上限；所有外部对象服务调用必须有超时，不得无限等待。
7. **秘密不变量**：不在日志、审计、错误、OpenAPI 示例或候选文件中输出密码、Access/Refresh、Cookie、私钥、材料原文或真实文件地址。
8. **对象不变量**：对象只存放在 MinIO/S3 Compatible 私有存储；数据库只保存 `objectRef`、业务关联、SHA-256、MIME、size 等元数据；任何原件读取必须先通过业务授权并形成文件访问审计。

### 14.2 公共浏览防滥用

- 公共列表按固定字段、固定稳定排序和 `pageNum`/`pageSize` 返回；不得按租户、内部 ID 或未公开条件筛选。
- 404、空列表、分页末页和撤回结果不能暴露私有市集是否曾经存在。
- 文本输出进行 UTF-8 长度限制和 HTML/脚本安全编码；公共数据不得把演示标识省略。

## 15. 前端实施合同（D）

### 15.1 页面/路由边界

- `/organizer/certification`：本组织当前认证、有效期、处理进度、补正任务和最小材料状态。
- `/organizer/certification/submit`：首次提交、补正、正常更新和重新认证；由服务端当前状态决定可见动作，前端不自拟状态转换。
- `/organizer/markets`：当前组织市集列表、申请窗口、现实生命周期、公开状态和责任指定摘要。
- `/organizer/markets/create`：创建市集；创建成功后显示“已创建未开放、未公开”，不自动跳转到公共发布成功。
- `/organizer/markets/:marketRef`：私有市集详情和命名状态命令；每次命令携带响应中的 `marketVersion`。
- `/public/markets`、`/public/markets/:marketRef`：匿名最小公开投影；不得复用私有详情组件。
- 不创建商户注册、商户认证、申请、摊位、签到、巡查、整改、归档或 Slice 5 完整公开页面。

### 15.2 前端行为

- 登录、当前上下文和权限使用 Slice 0 冻结接口；不把 `tenantId` 写入请求 body。
- 写操作显示服务端响应后的事实；请求中止或超时不得本地假定成功。
- 收到 `409` 必须重新读取当前资源并提示用户选择；不得静默覆盖他人更新。
- 收到中性 404 显示统一不可访问/不存在，不显示真实/随机差异。
- 认证更新期间必须同时展示“当前认证效力”和“处理进度”；不能把 `NORMAL_UPDATE` 渲染为失效。
- 材料上传只显示服务端校验和元数据结果，不显示物理对象地址；原件预览/下载入口只对后端授权返回，工作人员不显示入口。
- 组织失效六时间窗必须显示人工处理/暂停提示，不显示“自动恢复”或“自动允许参加”。
- 模拟市集始终显示“演示数据/非真实活动”。

### 15.3 前端测试合同

- A/B 两组织切换后，列表、详情、通知、待办和错误均不混入 B；客户端伪造组织参数不能扩大范围。
- 正常更新、重新认证、失效、补正和人工结论的按钮/状态互斥与后端合同一致。
- 创建后不自动开放、不自动公开；公开撤回后公共列表/详情一致收缩。
- 并发版本冲突、幂等回放、通知失败和关键待办失败均有可见且不误导的结果。

## 16. 集成合同和进程边界（D）

### 16.1 Slice 0 集成顺序

每个私有请求按以下顺序处理：

1. JWT Access/会话有效性验证。
2. 当前账户、固定角色和当前组织/活动上下文解析。
3. ScopeGuard 检查成员、授权、责任和对象归属。
4. 进入 Slice 1 事务并锁定 MySQL 事实。
5. 事务内写业务事实、Audit 和关键 Todo。
6. 提交成功后执行 Notice best-effort。

任何顺序错位都属于 Owned Defect 候选：不能先写业务再检查租户，不能用通知成功代替事务事实，不能在提交前把通知失败当作业务失败。

### 16.2 数据库集成

- 必须有真实 MySQL 执行 V1/V2（Slice 0）到 Slice 1 新迁移的顺序、约束、外键、当前唯一和并发证据；H2/内存数据库不能替代。
- 必须证明 `organizer`、`food_market` 是实际外键事实源；fixture 只能向同一 MySQL 锚点表装载 A/B 数据。
- 必须证明 Flyway 失败停止、不修改旧迁移、不执行破坏性 clean，且重复启动不会重复建表或破坏历史。

### 16.3 外部材料对象服务

Slice 1 固定使用正式架构的 MinIO/S3 Compatible 私有对象存储，不新增杀毒服务。对象存储适配器 MUST：

1. 为每个上传生成不透明 `objectRef`/对象键；不使用原始文件名、租户 ID 或可猜测路径，不把物理 URL 写入 MySQL 或返回 API。
2. 只接受 `application/pdf`、`image/jpeg`、`image/png`；同时校验请求 MIME、magic bytes、实际字节数（`1..10485760`）和服务端计算的 SHA-256。任一校验失败不得形成可用材料元数据。
3. 先完成业务授权和组织/案件范围校验，再以受控超时向私有存储写入/读取；上传成功后在 MySQL 材料记录中保存 `objectRef`、业务关联、SHA-256、MIME、size。数据库不保存二进制。
   对象存储写入与 MySQL 不是同一资源，业务成功判定以 MySQL 元数据/业务关联事务提交为准；若事务回滚，`objectRef` 不得进入任何成功响应或可读索引，适配器必须尽力删除未绑定对象，删除失败也不得把对象暴露为可读业务事实。
4. 原件读取先检查当前业务授权和材料关联，再写入文件访问 `AUDIT`；审计失败必须拒绝流式返回。读取响应只返回原始字节和 `Content-Type`/`X-Request-Id`，不得返回预签名 URL 或物理地址。
5. `ORGANIZER_STAFF`、游客和无关租户不得上传、读取或通过错误/元数据推断原件；上传/读取失败按 `MATERIAL_OBJECT` 或 `MATERIAL_ACCESS_AUDIT` 分类，不把对象服务成功当作人工认证结论。

## 17. 测试与验证矩阵（D）

Profiles：

- `Core Conformance`：所有实现 MUST 通过的确定性测试。
- `Extension Conformance`：只有实现对应 OPTIONAL 扩展时才要求；本包目前不包含必须扩展。
- `Real Integration Profile`：真实 MySQL、Slice 0 安全链、通知替身、前端 HTTP/浏览器环境的生产前验证；跳过不等于通过。

### 17.1 ORG Core

- `ORG-CORE-001`：有效组织管理员提交首次认证和 MAT-ORG-001—003；形成一个当前案件、三类受控材料版本、`currentEffectStatus=NOT_SUBMITTED`、`processKind=FIRST/processStatus=IN_REVIEW`、事务内 Audit/Todo；重复 key 回放不产生第二事实。
- `ORG-CORE-002`：缺失/不适用材料、未知材料码、重复当前案件、跨租户提交分别得到 `400/422/409/404`，不写成功历史。
- `ORG-CORE-003`：平台管理员要求补正后，组织管理员只能追加材料版本；原材料、原结论和原审计仍存在，案件回到人工处理。
- `ORG-CORE-004`：平台管理员形成 `APPROVED_VALID` 或 `REJECTED` 当前效力结论，处理进度与当前效力分离；仅成功结论者可写入；缺理由、非平台管理员、旧版本分别被阻断。
- `ORG-CORE-005`：当前有效认证执行正常更新；响应同时显示 `APPROVED_VALID` 和 `NORMAL_UPDATE/IN_REVIEW`；创建市集仍允许，不能自动失效。
- `ORG-CORE-006`：过期/失效/撤销/实质变化进入 `currentEffectStatus=INVALIDATED`；重新认证只改变 `processKind/processStatus`；新市集创建被 `422` 阻止；原历史不删除。
- `ORG-CORE-007`：重新认证成功形成新的当前认证引用；重新认证期间创建新市集被阻止；失败/补正按人工路径回流。
- `ORG-CORE-008`：组织工作人员不得读取组织认证原件、材料对象、提交/补正内容或结论；仅在既有 Slice 0 授权范围内返回最小业务状态；食品商户、游客和无关组织得到中性 404，不存在组织认证补正协助材料可见性。
- `ORG-CORE-009`：严格按 W1 创建市集前、W2 已创建未开放申请、W3 接收/处理申请期间已有申请但未作决定、W4 已作参加决定活动未开始、W5 活动进行中、W6 活动事实已结束/归档逐一验证；取消/终止不伪造成第六窗口，恢复由平台管理员确认、活动责任人重检，不能自动参加。
- `ORG-CORE-010`：认证提交 multipart 只接受 PDF/JPEG/PNG 且单文件不超过 10 MiB；MIME、magic bytes、实际 size、SHA-256 任一失败不写可用元数据；MySQL 不存二进制/物理 URL；授权原件读取先写文件访问 Audit，工作人员和游客均拒绝。

### 17.2 MARKET Core

- `MARKET-CORE-001`：当前有效企业法人组织管理员创建市集；初始为 `CREATED_NOT_OPEN + NOT_OPEN + UNPUBLISHED`；无效组织、错误地域、无权账户失败且无半提交。
- `MARKET-CORE-002`：同一 key 同语义回放只返回原市集；同 key 异语义 `409 IDEMPOTENCY_KEY_CONFLICT`；不生成第二市集。
- `MARKET-CORE-003`：申请开放/停止只改变申请轴；已开始/事实结束/取消/终止拒绝不合法开放；每次转换有版本、理由、Audit/Todo。
- `MARKET-CORE-004`：`POST /markets/{marketRef}/ready-to-start` 只能把合法市集推进到 `WAITING_TO_START`；仅 `WAITING_TO_START` 允许 `/start`；`/fact-end` 仍为人工明确命令；计划时间不自动改写事实时间。
- `MARKET-CORE-005`：开始前取消和开始后终止互斥；事实结束不能被终止覆盖；历史保留，重复动作幂等或明确冲突。
- `MARKET-CORE-006`：并发两个管理员执行同一状态命令，只有一个成功版本；另一个收到 `409 CONCURRENCY_CONFLICT`，无双当前、双审计成功或重复 Todo。
- `MARKET-CORE-007`：责任缺位、组织失效、活动不属于当前组织、Slice 0 授权撤回分别按中性 404/422 阻止，不接受客户端责任声明。

### 17.3 PUBLIC Core

- `PUBLIC-CORE-001`：未发布市集不出现在公共列表和详情；创建/开放不自动发布。
- `PUBLIC-CORE-002`：发布后公共列表/详情严格只返回 `marketRef`、`displayName`、`categoryCode`、`regionCode`、`venueSummary`、`plannedStartAt`、`plannedEndAt`、`demoDataFlag`；不含组织、租户、认证、材料、申请状态、内部公开状态、发布时间、内部更新时间、责任、审核、审计或内部原因。
- `PUBLIC-CORE-003`：撤回后公共列表不再返回；真实随机引用与跨租户私有目标不能通过公共 API 侧信道区分。
- `PUBLIC-CORE-004`：演示市集公开时 `demoDataFlag=true` 且 UI 显著标识；缺标识不能公开。
- `PUBLIC-CORE-005`：`pageNum` 默认 1，`pageSize` 默认 10、最大 100，跨页顺序稳定；使用公共市集专属列表 VO 的 `records`、`total`、`pageNum`、`pageSize`、`pages`，空结果不泄露私有数量或租户键。

### 17.4 Persistence / Transaction / Cross-cutting Core

- `DB-CORE-001`：真实 MySQL 执行候选迁移，检查 InnoDB、UTC `DATETIME(6)`、FK、`current_effect_status`/`process_kind`/`process_status` CHECK `ENFORCED`、对象 MIME/size/SHA-256 CHECK、唯一索引、生成列和旧迁移校验和；既有 `food_market` 锚点新字段仍为 NULL。
- `DB-CORE-002`：事务内 Audit 写失败时业务事实、历史和当前 Todo 全部回滚；客户端不收到成功。
- `DB-CORE-003`：事务内关键 Todo 写失败时业务整体回滚；提交后 Notice 替身失败时业务事实、Audit/Todo仍存在。
- `DB-CORE-004`：历史表拒绝 UPDATE/DELETE 路径；更正追加新行并关联 `auditRef`。
- `DB-CORE-005`：对象写入成功但 MySQL 业务事务回滚时，不形成材料元数据、成功响应或可读索引；同一 multipart 幂等 key 重试不产生重复材料事实。
- `SEC-CORE-001`：A/B 租户对详情、列表、搜索、分页、错误、通知、Todo、Audit 和文件引用完全隔离；不接受客户端 `tenantId`。
- `SEC-CORE-002`：JWT、Refresh、CSRF、五角色和冻结 Slice 0 回归逐项通过；Slice 1 不改变认证合同。
- `SEC-CORE-003`：`ORGANIZER_STAFF`、游客和跨租户账户无法上传/读取认证原件；授权读取形成文件访问 Audit，物理 URL 不出现在响应、日志或数据库。
- `API-CORE-001`：按新正式合同完成实际同步后，OpenAPI 解析、`21` paths、`24` 个唯一 operations、local ref 完整；分页 query key 为 `pageNum`/`pageSize`，所有写操作幂等 Header 完整，所有响应声明 `X-Request-Id`。
- `API-CORE-002`：400/401/404/409/422/503 使用 `Result<Void>`，错误体仅含与 HTTP 状态匹配的六位整数 `code`、中性 `msg`、`data: null`，响应头 `X-Request-Id` 稳定；不泄露 SQL、堆栈、内部 ID 或跨租户事实。

### 17.5 Frontend Core

- `FE-CORE-001`：组织认证双轴展示；正常更新不显示失效，重新认证/失效不显示有效。
- `FE-CORE-002`：市集创建后显示未开放/未公开；各命令以服务端响应为准，版本冲突不静默覆盖。
- `FE-CORE-003`：公共页面与私有页面 DTO/字段隔离；演示标识、撤回和空列表显示正确。
- `FE-CORE-004`：Slice 0 登录、上下文、退出/刷新、401/403/404 和 A/B 隔离回归不被 Slice 1 页面破坏。

### 17.6 Real Integration Profile

- `INT-001`：真实 MySQL V1/V2→Slice 1 迁移和并发锁/唯一性。
- `INT-002`：真实 Slice 0 JWT/ScopeGuard/Notice/Todo/Audit/Idempotency 集成；通知替身失败与关键 Todo 失败分开验证。
- `INT-003`：真实 MinIO/S3 Compatible 私有对象适配器验证上传、读取、超时、MIME/magic bytes/size/SHA-256、无物理 URL和访问审计；不接入杀毒服务。
- `INT-004`：前端 HTTP 和浏览器验收分别报告；HTTP 通过不能冒充浏览器 E2E 通过。

## 18. Definition of Done（D）

### 18.1 Core Conformance 必须交付

- [ ] 候选设计经正式审查并将 `OPEN_DECISIONS` 明确关闭；在关闭前不授权实现。
- [ ] 组织认证当前/案件/材料/历史表及 `MAT-ORG-001—003` 约束落地；正常更新与重新认证分离。
- [ ] `currentEffectStatus` 与 `processKind/processStatus` 在 DDL、DTO、API、状态机、审计和测试中保持分离；正常更新保持 `APPROVED_VALID`，重新认证保持对应非有效效力事实。
- [ ] 材料对象上传/读取合同落地：MinIO/S3 私有对象、PDF/JPEG/PNG、10 MiB、MIME/magic bytes/size/SHA-256 校验、元数据-only、业务授权和文件访问审计；无杀毒服务、无物理 URL、工作人员无原件权。
- [ ] 平台管理员人工结论、理由、审计和关键待办实现；AI/自动规则不能形成最终结论。
- [ ] 组织失效六时间窗及恢复重检路径逐项实现；不得自动形成参加决定。
- [ ] `food_market` 作为唯一父锚点完成前向扩展；市集创建、申请开放/停止、待开始、开始、事实结束、取消、终止和公开轴有状态/历史/版本。
- [ ] `ready-to-start` 形成 `WAITING_TO_START` 且只有该状态允许 `start`；计划时间不触发自动开始/结束。
- [ ] Slice 1 公共投影固定 allowlist；完整 Slice 5 公开收缩未提前实现。
- [ ] 新 Flyway 迁移只前向、旧迁移校验和不变、无新 tenant/role/父表/Outbox/MQ。
- [ ] 所有写操作具备 Slice 0 幂等、MySQL 事务、行锁/版本检查、回放 Header 和唯一约束。
- [ ] 成功业务、事务内 Audit、关键 Todo 的提交关系和提交后 Notice 失败不回滚关系有真实测试证据。
- [ ] A/B 租户、固定五角色、ScopeGuard、中性 404、JWT/Refresh/CSRF 和 Slice 0 全量回归通过。
- [ ] OpenAPI 3.1 解析通过，所有 `$ref`、operationId、状态码、分页和安全声明一致。
- [ ] 后端、数据库、集成、前端和负向测试结果分层记录；跳过/环境阻断不标为 PASS。

### 18.2 Extension Conformance

- [ ] Slice 1 不实现自动开始/事实结束调度；任何后续调度扩展必须另行设计，不得改变本包人工命令状态机。
- [ ] Slice 1 不增加公共字段；任何后续字段扩展必须另行审查，不得泄露 Slice 5 以后对象或改变当前 allowlist。

### 18.3 Real Integration Profile

- [ ] 在目标 Windows/JDK 21/Maven/Spring Boot/MySQL 环境执行真实迁移、HTTP、前端和通知/待办/审计替身验证。
- [ ] 记录每项测试的 `PASS`、`FAIL` 或 `NOT_RUN_ENVIRONMENT_BLOCKED`，不把环境端口、服务启动或 Mock 结果冒充业务事实。
- [ ] 记录 Flyway 版本、数据库版本、迁移校验和、OpenAPI 校验、测试夹具 A/B 和清理结果。

## 19. 正式批准后的实施门禁

本包 2026-08-16 的 1.0 内容经 Chat 独立审查 A、设计批准 PASS、设计冻结 PASS 正式批准并冻结；该事实仍是历史基线。当前文件包含的两个合同缺口定向修订已于 2026-08-18 经 Chat 独立审查 A、设计批准 PASS、设计冻结 PASS 正式重新批准并冻结。2026-08-19 统一响应、错误码、请求标识与分页同步合同亦经 Chat 最终独立复核 A 和项目负责人正式批准、冻结，成为后续 Slice 1 代码与实际 OpenAPI 实施必须遵守的当前合同。

- `DESIGN_PHASE_TEST_EXECUTION=NOT_RUN` 继续表示设计阶段没有执行工程实现测试，不表示设计缺陷或实现通过。
- 历史 1.0 基线的技术设计正文、状态机、DDL、Flyway 方案、OpenAPI、权限、错误码和测试合同继续保留；两个合同缺口定向修订已纳入当前冻结基线。
- 本次 2026-08-19 正式批准落盘仅更新治理元数据和 WORK-RESULT 正式记录，不改变已批准的技术设计语义；不执行代码、迁移、构建、测试、启动、数据库操作或 Git 写操作。

## FORMAL_APPROVAL_STATUS

CURRENT_STAGE=STAGE_4_ITERATIVE_DEVELOPMENT
CURRENT_SLICE=SLICE_1
CURRENT_SLICE_PHASE=BACKEND_IMPLEMENTATION_AUTHORIZED

HISTORICAL_SLICE_1_DESIGN_REVIEW=A
HISTORICAL_SLICE_1_DESIGN_APPROVAL=PASS
HISTORICAL_SLICE_1_DESIGN_FREEZE=PASS
SLICE_1_DESIGN_REVIEW=A
SLICE_1_DESIGN_APPROVAL=PASS
SLICE_1_DESIGN_FREEZE=PASS
SLICE_1_DESIGN_STATUS=FORMALLY_APPROVED_AND_FROZEN
JAVA_STYLE_API_CONTRACT_REVIEW=A
JAVA_STYLE_API_CONTRACT_APPROVAL=PASS
JAVA_STYLE_API_CONTRACT_FREEZE=PASS
JAVA_STYLE_API_CONTRACT_STATUS=FORMALLY_APPROVED_AND_FROZEN

OPEN_DECISIONS=NONE
OWNED_DEFECT=NONE
CONTRACT_DEVIATION=NONE
DESIGN_CONTRACT_GAP=NONE
BLOCKERS=NONE

HISTORICAL_BACKEND_IMPLEMENTATION_AUTHORIZED=YES
BACKEND_IMPLEMENTATION_AUTHORIZED=YES
BACKEND_IMPLEMENTATION_AUTHORIZATION_STATUS=FORMALLY_APPROVED
FRONTEND_IMPLEMENTATION_AUTHORIZED=NO
SLICE_2_AUTHORIZED=NO

OD-01=APPROVED_AND_FROZEN
OD-02=APPROVED_AND_FROZEN
OD-03=APPROVED_AND_FROZEN
OD-04=APPROVED_AND_FROZEN

DEFECT-01=CLOSED
DEFECT-02=CLOSED
DEFECT-03=CLOSED
DEFECT-04=CLOSED
DEFECT-05=CLOSED
DEFECT-06=CLOSED

SLICE_1_OPENAPI_PATHS=21
SLICE_1_OPENAPI_OPERATIONS=24
UNIQUE_OPERATION_IDS=24
UNRESOLVED_LOCAL_REFS=0
HISTORICAL_TECHNICAL_DESIGN_BODY_CHANGED=NO
TECHNICAL_DESIGN_SEMANTICS_FREEZE=PASS
TECHNICAL_DESIGN_BODY_CHANGED=NO

## OPEN_DECISIONS

`NONE`

## REVISION_REPORT

- `OD-01` 已按 MinIO/S3 Compatible 私有对象存储、元数据-only、PDF/JPEG/PNG、10 MiB、MIME/magic bytes/size/SHA-256、业务授权原件读取和文件访问审计落盘。
- `OD-02` 已按八字段活动期公共 allowlist、Slice 1 PUBLIC-MGMT-01/03 与 PUB-01/02 基础、Slice 5 边界落盘；未映射为 `FR-MARKET-05`。
- `OD-03` 已补齐 `POST /markets/{marketRef}/ready-to-start`、`WAITING_TO_START` 可达性、仅人工命令、幂等/权限/审计/测试合同；计划时间不自动变更状态。
- `OD-04` 已固定既有 `food_market` 行为仅范围锚点；迁移不回填 Slice 1 字段，业务操作只接受 Slice 1 正式创建且生命周期非 NULL 的市集，无 legacy-adopt API。
- `DEFECT-01` 已修正 ORG FR-ORG-01—06 映射，并同步 API、双轴状态、测试和 DoD。
- `DEFECT-02` 已修正 MARKET FR-MARKET-01—05 映射；FR-MARKET-05 仅承载主办组织认证异常六时间窗人工治理，公开发布/撤回不再归入该 FR。
- `DEFECT-03` 已严格改为 W1 创建前、W2 已创建未开放申请、W3 接收/处理申请期间已有申请未作决定、W4 已作参加决定未开始、W5 进行中、W6 事实结束/归档；取消/终止不再伪造成第六窗口，并同步治理、恢复、TODO/AUDIT 和测试。
- `DEFECT-04` 已补齐 `WAITING_TO_START` 路径和 `/ready-to-start` OpenAPI 操作；本轮静态计数为 `21` paths、`24` 个唯一 operations、`0` 个未解析本地 `$ref`。
- `DEFECT-05` 已将 `currentEffectStatus` 与 `processKind/processStatus` 分离，并同步 DDL/CHECK、领域模型、DTO/OpenAPI、算法和测试。
- `DEFECT-06` 已删除不存在的 Slice 0 组织认证补正协助授权和材料可见性假设；工作人员只保留既有授权范围内的最小业务状态可见，不获得原件、提交/补正或结论权。

## CURRENT_FORMAL_BASELINE

- 2026-08-16 的 `A / PASS / FROZEN` 与后端实施授权继续作为历史 Slice 1 1.0 基线保留。
- 两个合同缺口定向修订已于 2026-08-18 获 Chat 独立审查 A、设计批准 PASS、设计冻结 PASS，当前版本为正式有效的 `FORMALLY_APPROVED_AND_FROZEN` 基线。
- structuredFacts 十键封闭注册表、`CORRECTION_REQUIRED` 三值 request/decision/DDL/内嵌 OpenAPI 合同以及 21 paths / 24 operations / 24 unique operationIds / 0 unresolved refs 均保持不变。
- 当前正式基线已产生 `BACKEND_IMPLEMENTATION_AUTHORIZED=YES`；前端和 Slice 2 仍保持未授权。

## OWNED_DEFECT

`NONE`

## BLOCKERS

`NONE`

说明：`DESIGN_PHASE_TEST_EXECUTION=NOT_RUN` 仅表示设计阶段没有执行工程实现测试，不是设计缺陷或实现通过；2026-08-16 后端实施授权作为历史基线保留，2026-08-18 当前正式基线重新产生后端实施授权；前端和 Slice 2 仍未授权。

## FILES_READ

- `需求分析/docs/REQUIREMENTS.md`
- `架构与详细设计/docs/ARCHITECTURE.md`
- `架构与详细设计/docs/DATABASE.md`
- `架构与详细设计/docs/API.md`
- `架构与详细设计/docs/SECURITY.md`
- `架构与详细设计/docs/SLICE-0-实施设计包.md`
- `需求分析/docs/requirements/baseline/02-业务规则与审核边界.md`
- `需求分析/docs/requirements/baseline/02A-材料清单与适用规则.md`
- `需求分析/docs/requirements/baseline/03-端到端业务流程.md`
- `需求分析/docs/requirements/baseline/04-业务状态与异常规则.md`
- `需求分析/docs/requirements/baseline/05-功能模块与MVP需求.md`
- `需求分析/docs/requirements/baseline/06-MVP优先级与实施切片.md`
- `架构与详细设计/docs/WORK-RESULT.md`

## FILES_MODIFIED

- `架构与详细设计/docs/SLICE-1-实施设计包.md`（本轮仅落盘正式批准元数据和治理状态；技术设计正文未修改。）
- `架构与详细设计/docs/WORK-RESULT.md`（文末追加一条 Slice 1 正式批准落盘记录。）
