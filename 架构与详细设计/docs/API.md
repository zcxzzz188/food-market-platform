# API 设计

| 元数据 | 内容 |
|---|---|
| 文件路径 | `docs/API.md` |
| 版本 | 1.0 |
| 候选形成日期 | 2026-08-12 |
| 原正式批准日期 | 2026-08-05（原正式基线） |
| 本次同版本技术基线替换正式批准日期 | 2026-08-12 |
| 旧正式基线状态 | 正式批准 / 正式生效；2026-08-12 历史批准事实保留 |
| 当前变更标识 | `NEW_CHANGE_CANDIDATE`：2026-08-19 统一响应、错误码、请求标识与分页合同变更 |
| 当前变更状态 | `FORMALLY_APPROVED_AND_FROZEN`；Chat最终独立复核A；项目负责人正式批准 |
| 当前变更正式生效日期 | 2026-08-19 |
| 当前变更范围 | 仅 `Result<T>`、整数错误码、`X-Request-Id` 和 pageNum/pageSize 分页合同；不改变业务、安全、租户、数据或状态语义 |
| 当前阶段 | 阶段4 迭代开发（正式技术基线变更控制） |
| 项目 | 《面向浙江省食品类美食市集的多租户商户准入、智能资质核验与现场履约管理平台》 |
| 上游 ARCHITECTURE | 正式1.1，作为本轮修改前输入；SHA-256：`EC6E91B11D8000E5098334A15B86C3AC2407207DFA0771BB92CC6214CCD4AFC3` |
| 上游 DATABASE | 正式1.1，作为本轮修改前输入；SHA-256：`ED875A9E06585393C4B0025546FCB3C329D5ED80E6ECC62F071CD675D3453011` |
| API风格 | REST风格HTTP API和JSON继续作为首版方向；当前正式合同统一普通 JSON `Result<T>`、真实 HTTP status、`X-Request-Id` 与 pageNum/pageSize；版本前缀演进仍待正式治理 |
| 批准边界 | 本文1.0已于2026-08-12完成同版本技术基线替换正式批准；承接逻辑API契约、操作目录、范围、错误、并发、文件和AI边界，不代表OpenAPI、代码、部署或工程实现已经批准。 |
| OpenAPI实施边界 | `OPENAPI_IMPLEMENTATION_CHANGED=NO`；`OPENAPI_FUTURE_SYNC_REQUIRED=YES` |

> 本文版本1.0同版本技术基线替换已于2026-08-12完成Chat独立审查A和用户正式批准，继续表达既有业务用例、数据所有权和范围边界，不新增业务角色、状态、流程、FR、AC或审批层级。本文不创建OpenAPI、SECURITY、ADR、代码、SQL、迁移或工程文件。JWT Access/Refresh方向已正式批准；具体传输、Token参数、错误码字典和传输细节仍待后续确认。

> `OLD_FORMAL_BASELINE` 与 2026-08-19 变更严格分离：2026-08-12 批准历史不删除；原 `NEW_CHANGE_CANDIDATE` 已经 Chat 最终独立复核 A 和项目负责人正式批准，`CURRENT_CHANGE_STATUS=FORMALLY_APPROVED_AND_FROZEN`。该正式合同冻结不表示实际 OpenAPI、代码或测试已同步，不授权在本次治理落盘中修改工程实现。

## 1. 目的、范围与非目标

### 1.1 目的与范围

本文为Vue Web前端与Java 21/Spring Boot 3.x方向模块化单体之间的正式接口边界，并定义Java与独立Python AI Service之间的受控HTTP REST集成边界；覆盖游客公开读取、受控业务命令、必要查询、文件与AI辅助、通知待办、审计历史和内部模块契约。它将API入口、服务端范围校验、数据所有模块、追加历史和人工最终责任的分工明确化。

接口只为正式业务用例设计，写操作必须进入相应数据所有模块的应用用例；不为DATABASE的54个逻辑实体机械生成CRUD。外部对象一律以独立业务编号或不透明外部标识引用，内部`BIGINT`主键不对外暴露。

### 1.2 非目标

- 不确定JWT Access/Refresh的传输载体、TTL、刷新/撤销、算法、密钥或完整权限矩阵；它们由后续SECURITY专项承接。
- 不确认OpenAPI文件、生成时机、网关、MinIO/S3具体产品、Python AI Service运行方式、AI提供方、上传协议或部署拓扑。
- 不提供万能状态修改、万能更正、跨模块写入、跨租户查询或以`newStatus`为中心的接口。
- 不向游客开放内部事实、认证原件、活动审核、巡查、整改、审计或AI内部结果。
- 不把通知投递、AI辅助或公开投影副本作为业务最终结论或事实源。

## 2. API设计原则

1. **业务动作优先**：状态变化只由明确动作触发，例如提交申请、要求补正、作出参加决定、提交整改、人工复查和最小归档；客户端不得提交任意`newStatus`。
2. **服务端范围裁决**：API入口解析身份，并按操作校验平台、组织或租户、活动、商户自身和公开范围。客户端选择的组织、活动或商户仅是待验证引用，不能自行声明角色、租户、责任人或正式状态。
3. **责任域不合并**：平台认证、活动复核/专项确认/参加决定和现场履约分别调用各自数据所有模块。当前活动审核责任人是逐场指定的既有成员，不是新角色；平台人员不能代作参加决定。
4. **最小披露**：无权、跨范围和游客请求统一最小化披露；详情、列表、搜索、导出、文件、通知、错误和异步任务同等执行范围校验。游客只读`public_projection`。
5. **追加事实与当前视图并存**：命令创建状态迁移、结论、材料版本、责任指定、现场事实或更正等追加记录，并更新受控当前视图；二者不得互相替代。
6. **AI只辅助**：AI输出是可追溯的辅助结果。失败、超时、低置信度、冲突或不可识别转人工，不阻断人工路径，也不能形成认证、专项确认、复核、参加决定或整改关闭结论。
7. **文件不等于授权**：文件ID、存储引用、预览地址和下载地址均不是授权凭据；每次上传完成确认、预览或下载都重新依据关联业务事实校验范围。
8. **模块所有权受控**：模块化单体允许内部应用命令、受控查询和只读摘要契约，但其他模块不得直接写入他方数据或绕过其用例。

## 3. REST风格HTTP API与范围上下文

### 3.1 外部HTTP方向

正式首版采用JSON的REST风格HTTP API，并以`/api/v1`作为**候选**版本前缀，例如`/api/v1/markets/{marketRef}/applications`。最终前缀形式、弃用策略和版本协商方式均为`[待确认]`。资源路径使用复数业务名词，命令使用受限动作子路径；读操作优先`GET`，创建使用`POST`，受控的当前资料更新使用`PATCH`，不以`PUT /resources/{id}/status`等万能状态接口表达业务。

本次从 cursor/旧 Envelope 调整为 pageNum/pageSize/`Result<T>` 的 API contract change 已正式批准并冻结。实际 OpenAPI 和前端尚未按新合同实施，当前正式合同不保留两套外部参数或双响应包络；后续实现必须拒绝旧 cursor 参数，不得静默改义。当前合同冻结后如需不兼容变更，必须通过正式版本化或兼容流程处理。

API入口按以下顺序处理受控请求：验证JWT身份 → 建立受控范围上下文 → 对目标对象执行最小必要范围校验 → 调用数据所有模块用例 → 在同一业务事务写入业务事实、当前视图和必要审计 → 事务提交后安排待办/通知。Redis缓存只作可失效性能优化，不替代范围校验或MySQL正式事实；通知失败仅记录投递失败，不回滚已形成的业务事实。

### 3.2 身份、角色与范围模型

| 上下文维度 | 服务端来源和使用规则 | 客户端限制 |
|---|---|---|
| 身份与固定角色 | 由JWT验证后的身份与`user_account`/固定角色关系解析；仅用于判定某操作的受控能力。 | 不接收客户端自报角色或JWT自报范围作为授权依据。 |
| 平台范围 | 平台管理员、平台认证审核员的操作在平台级对象范围内判定。 | 不因路径中含平台资源就自动获权。 |
| 组织/租户范围 | 根据组织成员关系和操作目标验证；租户是隔离范围，不是业务角色。 | 不接收任意`tenantId`作为信任输入。 |
| 活动范围 | 依据活动授权和当前活动审核责任指定判定；最终活动结论还需校验当前责任人。 | 不可通过前端选择活动绕过授权或指定。 |
| 商户自身范围 | 商户只访问、提交或更正自身事实；认证可受控复用摘要，但活动数据不共享。 | 不可引用他商户的材料、申请或整改。 |
| 公开范围 | 游客不建业务账户，只能由公开配置导出的`public_projection`读取当前允许字段。 | 不支持游客以编号探测私有对象。 |

## 4. 通用HTTP契约

### 4.1 方法、日期时间、分页与过滤

- 所有日期时间使用带时区偏移的ISO 8601字符串；业务有效期仅在其适用时使用ISO 8601日期。时区展示与服务器存储策略为`[待确认]`。
- `GET`只读取授权范围内的当前视图、追加历史或公开投影。分页参数统一为`pageNum`、`pageSize`，默认分别为1、10；`pageNum`最小为1，`pageSize`最小为1、最大为100。
- 分页输入必须属于具体业务查询 DTO；响应必须属于具体业务`XxxListVO`并包含`records`、`total`、`pageNum`、`pageSize`、`pages`。禁止公共`PageDTO`、`PageVO`、`PageResult`、`CommonPage`或分页 Envelope，禁止直接暴露 PageHelper 的`Page`/`PageInfo`。
- 过滤字段仅限操作目录或后续OpenAPI明确列出的受控字段；服务端先应用范围，再应用过滤、排序和分页。模糊搜索、导出和统计不得成为跨范围旁路。
- 命令使用`POST`或动作明确的`PATCH`；仅当正式业务允许修改当前资料时使用`PATCH`，且不得借此改变正式结论或状态。
- 请求进入后复用既有 requestId 机制，接收或生成 requestId 并写入 MDC/服务端日志；所有成功、失败、文件及流式响应都通过`X-Request-Id` response header返回。普通 JSON body 不包含`requestId`。
- 相关资源使用外部`ref`，不返回内部数据库主键、表名、存储路径或SQL信息。

### 4.2 响应和错误形状示例

普通 JSON API 的唯一公共外层字段固定为`code`、`msg`、`data`，Java 表达为`Result<T>`；禁止 raw `Result`。`expectedVersion`仅表达乐观锁语义，其放在请求体、条件请求头或其他方式尚未决定。

**单资源响应**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "ref": "mkt_[待确认]",
    "type": "market",
    "attributes": { "name": "示例市集", "currentState": "[按正式状态规则返回]" },
    "version": "[待确认：并发版本表达]"
  }
}
```

响应 Header 必须包含：`X-Request-Id: <request-id>`。

**业务列表响应（示例：MarketListVO）**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "records": [{ "ref": "pub_[待确认]", "type": "public-market" }],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "pages": 1
  }
}
```

**命令提交响应**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "commandId": "cmd_[待确认]",
    "result": "accepted-or-completed",
    "resourceRef": "app_[待确认]",
    "currentView": { "version": "[待确认]" }
  }
}
```

真实 HTTP status 继续表达传输结果：创建可以返回201、异步接受可以返回202；成功 body 的`code`仍固定为200，表示业务成功而不是复制 HTTP status。

**错误响应**

```json
{
  "code": 404001,
  "msg": "目标不存在或当前不可访问。",
  "data": null
}
```

错误响应 Header 同样必须包含`X-Request-Id`。失败 body 不返回`fieldErrors`、`details`、resourceRef、requestId、异常栈或内部信息；字段级细节由稳定错误码、对外中性`msg`和服务端 requestId 日志关联处理。

**错误码与 HTTP status 规则**

1. `Result.code` 类型固定为`Integer`。成功固定`200`；错误采用六位`HHHSSS`，前三位必须等于实际 HTTP 错误状态，后三位为该状态分类内永久稳定、不复用的语义序号。
2. `ErrorCode` 同时定义`Integer code`、`HttpStatus httpStatus`、`String defaultMsg`。不得把所有业务错误压成400，不得让 HTTP status 与 body code 前三位矛盾。
3. 现有`VALIDATION_FAILED`、`UNAUTHENTICATED`、`FORBIDDEN`、`FORBIDDEN_OR_NOT_FOUND`、`CONCURRENCY_CONFLICT`、`IDEMPOTENCY_KEY_CONFLICT`、`INTERNAL_ERROR`、`DEPENDENCY_UNAVAILABLE`等字符串标识继续作为迁移登记、日志和审计语义；后续实现前逐项分配稳定整数，不删除、不复用、不合并原错误分类。
4. 本候选只固定编码规则和迁移方法，不凭空新增几十个业务错误码。普通 Controller 不手写错误 Result，而是抛`BusinessException`并由`GlobalExceptionHandler`归一化。

**文件元信息等普通 JSON 响应**

```json
{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "fileRef": "file_[待确认]",
    "name": "[受控显示名]",
    "contentType": "[待确认]",
    "size": "[待确认]",
    "integrity": { "algorithm": "[待确认]", "value": "[待确认]" },
    "access": "authorization-required"
  }
}
```

文件下载、SSE、streaming 等协议型响应不强制套`Result<T>`，但必须保持真实 HTTP status、`X-Request-Id`、授权、审计和最小披露。

### 4.3 外部标识、并发与幂等

- 外部`ref`或业务编号与内部`BIGINT`主键分离；外部标识的生成方式、格式与可枚举性为`[待确认]`。
- 当前可更新对象按DATABASE的`version BIGINT`方向执行乐观锁。命令必须携带其所需的当前版本语义；字段、请求头或条件请求的最终传递方式为`[待确认]`。追加事实不以覆盖旧记录替代版本冲突处理。
- 创建不可逆或可能重试的外部命令应使用受控幂等键；键的传递位置、作用域、冲突规则和保留时长均为`[待确认]`。同一键且同一语义请求返回原成功结果并标记`replayed: true`；仅同一键但不同语义请求返回`IDEMPOTENCY_KEY_CONFLICT`，且不能形成第二份事实。
- 数据库唯一约束与业务用例共同防止重复申请、双当前活动责任人、重复当前参加决定、重复当前摊位分配和并发复查关闭；API幂等不替代这些约束。

## 5. 游客公开API

游客API无登录前提，但每个请求只能从`public_projection`读取允许公开的最小字段。它不访问内部市集、商户、摊位、认证、材料或审计表；未发布、撤回或活动后收缩的对象以最小披露方式处理。

| 操作 | 候选路径 | 读取边界 |
|---|---|---|
| 公开市集列表 | `GET /api/v1/public/markets` | 仅当前允许公开的市集投影，支持受控分页和过滤。 |
| 公开市集详情及允许公开的商户/摊位 | `GET /api/v1/public/markets/{marketRef}` | 仅该公开投影及其当前允许子投影；不返回内部引用。 |

## 6. 身份、组织成员、活动授权与逐场责任指定API

受控身份接口只暴露服务端已经判定的最小上下文，不把认证实施方案预设为已批准。组织成员、活动授权与活动审核责任指定是不同事实：前两者由身份、授权与租户边界模块拥有，逐场责任指定由主办组织与市集模块拥有。

## 7. 主办组织、市集、商户注册及双认证API

主办组织认证由平台管理员在组织治理边界内处理；商户主体和经营资质认证由平台认证审核员形成平台级人工最终结论。认证处理进度与当前效力分离，正常更新或提前续期不得自动使原有效认证失效。

## 8. 活动申请、复核、专项确认与参加决定API

活动申请提交、活动复核、食品摊贩专项确认和参加决定均在活动准入模块内完成。双认证均当前有效才可提交申请；恢复认证后不自动恢复原申请，商户确认继续后由当前活动审核责任人从最近受影响点重新检查。专项确认和参加决定均追加保留历史，最多一条当前有效结果。

活动准入仅通过受控认证摘要查询读取两项认证的当前效力、必要版本/有效期和最小适用信息；不得读取平台认证原件、完整材料版本或AI内部结果。

## 9. 摊位、签到、巡查、整改与复查API

现场履约API只能在获准参加和适用的活动范围内使用。商户整改提交与AI辅助均不能关闭整改；人工复查根据证据形成关闭或继续整改的事实。现场补记必须记录来源和理由，不能覆盖既有签到或巡查事实。

## 10. 归档、公开配置与公开投影API

活动事实结束后，归档、公开配置和公开投影由归档与公开模块拥有。正常完成与带未解决异常的最小归档是不同结果；后者不得被覆盖成正常完成。公开配置的发布、撤回、收缩和继续公开依据均追加留痕；公开投影只是可重建的读取副本。

## 11. 文件、AI、通知、待办、审计、历史与更正API

文件上传方式、大小上限和病毒/内容检查细节均为`[待确认]`，但文件元信息必须关联受控业务用途和范围，并通过认证材料、活动材料、巡查证据、整改材料或归档材料等类型化业务关联表达归属。预览、下载和导出每次重新校验业务范围；文件查询仅返回有权对象的最小元信息和受控业务关联结果，不把文件ID、存储引用或关联对象存在性泄露给无权者。错误上传、误收或业务失效文件走受控处置记录，不以物理删除或普通更新覆盖历史。AI任务只能受控引用必要材料版本，查询结果不得向主办方或游客泄露AI内部细节；有权人工可以追加纠正辅助结果，但纠正不替代最终业务结论。

历史查询与更正须按对象责任域受控进行。不存在通用`/corrections`重开一切对象的接口：各资源类别使用受限路径、可发起者、确认者和最近受影响处理点；原事实永久保留。

## 12. API操作目录

目录共42个操作组：8个编号组，38个外部HTTP操作组和4个模块化单体内部契约组。操作组不是实际HTTP接口数：目录表中的外部路径省略候选`/api/v1`前缀（第5节示例保留完整前缀），共表达78条外部HTTP方法/路径候选；内部契约组共含7个具名内部契约。每行依次覆盖操作类型/所属逻辑模块、允许参与者和范围、候选方法路径、前置条件及请求摘要、响应及主要数据对象、追加历史/幂等/并发/审计要求、主要错误类别和正式依据。`E`=外部API，`I`=内部契约。

### 12.1 `API-PUB-*`（2个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-PUB-001 公开市集列表 | E；归档与公开 | 游客；公开范围 | `GET /public/markets` | 仅受控过滤、`pageNum/pageSize` 分页 | `Result<PublicMarketListVO>` 最小列表 | 只读；不暴露内部版本；可审计访问类别 | `INVALID_QUERY`、最小化`NOT_FOUND`；R模块1、02§6、DATABASE§5/11 |
| API-PUB-002 公开市集详情 | E；归档与公开 | 游客；单一公开市集投影 | `GET /public/markets/{marketRef}` | `marketRef`仅作投影定位 | 市集及允许公开商户/摊位投影 | 只读；撤回/收缩即时按当前投影生效；不泄露私有存在性 | `NOT_FOUND_OR_NOT_PUBLIC`；R模块1/19、03 F15、04§18 |

### 12.2 `API-IAM-*`（4个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-IAM-001 读取当前受控上下文 | E；身份、授权与租户边界 | 已认证账户；自身 | `GET /me/context` | 服务端认证已完成；不接收角色声明 | 固定角色、组织成员、活动授权的最小摘要 | 只读；不得返回凭据或跨范围授权细节 | `UNAUTHENTICATED`；R模块2/22、ARCH§10 |
| API-IAM-002 查询组织成员 | E；身份、授权与租户边界 | 主办方管理员；本组织 | `GET /organizers/{organizerRef}/members` | 有组织治理范围 | `organizer_member`最小列表 | 只读；范围先于分页；访问审计 | `FORBIDDEN_OR_NOT_FOUND`；R模块4、DATABASE§4 |
| API-IAM-003 建立或撤销组织成员关系 | E；身份、授权与租户边界 | 主办方管理员；本组织 | `POST /organizers/{organizerRef}/members`；`POST /organizers/{organizerRef}/members/{memberRef}/revoke` | 成员身份、组织范围和业务理由有效 | 成员关系当前视图及外部`memberRef` | 追加授予/撤销；幂等键；版本冲突；审计责任人和理由 | `SCOPE_DENIED`、`CONFLICT`、`VALIDATION_FAILED`；R模块4、DATABASE§4/8 |
| API-IAM-004 授予或撤销活动授权 | E；身份、授权与租户边界 | 主办方管理员；本组织指定活动 | `POST /markets/{marketRef}/authorizations`；`POST /markets/{marketRef}/authorizations/{authorizationRef}/revoke` | 有效成员、组织和活动归属 | `market_authorization`当前摘要 | 追加授权变更；幂等键；当前关系并发控制；审计 | `SCOPE_DENIED`、`ACTIVITY_NOT_ELIGIBLE`；R模块4/22、02§7、DATABASE§10 |

### 12.3 `API-ORG-*`（5个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-ORG-001 提交主办组织认证 | E；主办组织与市集 | 主办方管理员/获授权参与者；组织 | `POST /organizers/{organizerRef}/certifications/submissions` | 企业法人范围、适用MAT-ORG材料和文件引用 | 组织认证提交及受控当前摘要 | 材料版本和提交追加；幂等键；审计 | `MATERIAL_INAPPLICABLE`、`SCOPE_DENIED`；R模块3、02A§4.1、04§5 |
| API-ORG-002 组织认证人工结论 | E；主办组织与市集 | 平台管理员；平台/组织 | `POST /organizer-certification-submissions/{submissionRef}/reviews` | 有权人工审核；不得由AI形成结论 | 人工结论、当前效力/处理进度摘要 | 审核和分维迁移追加；版本检查；审计；通知失败不回滚 | `RESPONSIBILITY_DENIED`、`CONCURRENCY_CONFLICT`；02§2、04§5、DATABASE§8 |
| API-ORG-003 创建市集 | E；主办组织与市集 | 主办方管理员；本组织 | `POST /organizers/{organizerRef}/markets` | 主办组织认证当前有效、MVP活动范围符合 | `food_market`外部引用和当前视图 | 创建/初始迁移追加；幂等键；审计 | `ORGANIZER_NOT_ELIGIBLE`、`DUPLICATE_BUSINESS_REF`；03 F01、04§6 |
| API-ORG-004 受控修改市集资料 | E；主办组织与市集 | 主办方管理员；本组织市集 | `PATCH /markets/{marketRef}` | 仅已批准可修改的当前资料；不含状态/归档/公开 | 更新后的市集当前资料和版本 | 修改理由及审计；乐观锁；不覆盖生命周期迁移 | `CONCURRENCY_CONFLICT`、`IMMUTABLE_FIELD`；R模块5、04§6 |
| API-ORG-005 市集生命周期动作与责任指定 | E；主办组织与市集 | 主办方管理员；本组织活动 | `POST /markets/{marketRef}/actions/open-applications`；`POST /markets/{marketRef}/actions/stop-applications`；`POST /markets/{marketRef}/actions/start`；`POST /markets/{marketRef}/actions/end`；`POST /markets/{marketRef}/actions/cancel`；`POST /markets/{marketRef}/actions/terminate`；`POST /markets/{marketRef}/reviewer-assignments` | 动作前置及当前状态符合04；指定者须为有效成员且有活动授权 | 市集迁移或`activity_reviewer_assignment`当前摘要 | 每次动作/指定追加；幂等键；版本和当前唯一约束；事务内必要审计，提交后待办安排 | `INVALID_TRANSITION`、`REVIEWER_NOT_AUTHORIZED`；R模块4/5、02§2、04§6、DATABASE§10 |

### 12.4 `API-CERT-*`（8个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-CERT-001 注册商户 | E；商户注册与平台认证 | 食品商户；自身 | `POST /merchants/registrations` | 商户类型和最小注册资料 | `merchant`及注册历史外部引用 | 注册历史追加；幂等键；重复归属校验；审计 | `DUPLICATE_OR_DISPUTED_IDENTITY`；R模块6、03 F02、04§7 |
| API-CERT-002 提交商户资料受控更正 | E；商户注册与平台认证 | 食品商户；自身 | `POST /merchants/{merchantRef}/profile-correction-requests` | 仅可证明的资料错误；不得修改认证/活动结论 | 更正请求和受控后续资料视图 | 追加更正申请与理由；确认责任另行校验；审计 | `CORRECTION_NOT_ALLOWED`；04§22、DATABASE§8 |
| API-CERT-003 提交主体认证或材料版本 | E；商户注册与平台认证 | 食品商户；自身 | `POST /merchants/{merchantRef}/subject-certifications/submissions` | 适用MAT-FS或MAT-VS及文件引用通过用途校验 | 主体认证提交、材料版本和AI可处理标识 | 提交/材料版本追加；幂等键；不直接形成通过结论 | `MATERIAL_REQUIRED`、`FILE_SCOPE_DENIED`；R模块7、02A§3—8、04§8 |
| API-CERT-004 提交经营资质认证或材料版本 | E；商户注册与平台认证 | 食品商户；自身 | `POST /merchants/{merchantRef}/qualification-certifications/submissions` | 主体认证门禁及适用MAT-FQ/MAT-VQ分支 | 经营资质提交、材料版本摘要 | 追加；幂等键；正常更新进度不改变原当前效力 | `SUBJECT_CERT_NOT_EFFECTIVE`、`MATERIAL_INAPPLICABLE`；R模块8、02§2、02A§3/4、04§9 |
| API-CERT-005 发起或读取AI材料辅助 | E；商户注册与平台认证 | 商户自身提交；平台认证审核员读取；各自最小范围 | `POST /certification-submissions/{submissionRef}/ai-tasks`；`GET /ai-tasks/{taskRef}` | 已授权材料版本；AI仅辅助 | `ai_processing_task`和辅助结果摘要，不含最终结论 | 任务、输入引用、结果/失败与人工纠正均留存；幂等键；AI失败转人工 | `AI_UNAVAILABLE`、`INPUT_NOT_ALLOWED`；R模块9、02§4、02A§8、04§19 |
| API-CERT-006 平台认证人工审核与补正 | E；商户注册与平台认证 | 平台认证审核员；平台/商户 | `POST /certification-submissions/{submissionRef}/reviews`；`POST /certification-submissions/{submissionRef}/rectification-requests` | 有权人工；可引用AI辅助但不采纳为自动结论 | `certification_review`、当前效力/处理进度和待办摘要 | 人工结论、补正、分维迁移追加；版本检查；审计和通知 | `RESPONSIBILITY_DENIED`、`CONCURRENCY_CONFLICT`；02§2—4、04§8/9 |
| API-CERT-007 认证最小摘要受控查询 | I；商户注册与平台认证 | 活动准入、现场履约模块；仅受控调用 | `CertificationSummaryQuery(merchantRef, purpose, marketRef?)` | 调用方声明的目的由内部策略再验证 | 两项认证当前效力、必要版本/有效期和最小适用摘要 | 只读；记录调用目的和范围；不得返回原件或AI详情 | `SUMMARY_NOT_AVAILABLE`、`SCOPE_DENIED`；02§5/7、DATABASE§4/9 |
| API-CERT-008 人工纠正AI辅助结果 | E；商户注册与平台认证 | 平台认证审核员，或适用活动的当前活动审核责任人；服务端范围校验通过的受控范围 | `POST /ai-tasks/{taskRef}/assistance-corrections` | 有权人工、已关联材料版本及明确纠正理由；AI结果不等于业务结论 | `ai_assistance_result`人工纠正关系及后续人工处理摘要 | AI纠正事实必须通过商户注册与平台认证模块的应用用例追加，保留原AI结果、纠正内容、责任和时间；幂等键；横切支撑仅承担文件、审计、通知和待办，不直接写入`ai_assistance_result`；不自动形成认证或活动结论 | `AI_CORRECTION_NOT_ALLOWED`、`SCOPE_DENIED`；02§4、02A§8、04§19、DATABASE§4/7 |

### 12.5 `API-ADM-*`（6个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-ADM-001 提交活动申请 | E；活动准入 | 食品商户；自身及目标活动 | `POST /markets/{marketRef}/applications` | 两项认证当前有效；活动开放；适用MAT-ACT；系统形成认证检查事实 | `activity_application`、材料和提交节点检查摘要 | 提交与检查追加；幂等键；不重复申请约束；审计 | `CERTIFICATION_GATE_FAILED`、`MARKET_NOT_ACCEPTING`；R模块10、02§2/8、04§10 |
| API-ADM-002 撤回申请或确认继续 | E；活动准入 | 食品商户；自身申请 | `POST /applications/{applicationRef}/withdraw`；`POST /applications/{applicationRef}/confirm-continue` | 撤回或认证恢复后的等待确认状态符合04 | 当前申请及后续处理点摘要 | 动作追加；幂等键；版本检查；审计、待办 | `ACTION_NOT_AVAILABLE`、`CONCURRENCY_CONFLICT`；03 F05、04§10/20 |
| API-ADM-003 活动级复核与补正要求 | E；活动准入 | 当前活动审核责任人；获授权活动 | `POST /applications/{applicationRef}/activity-reviews`；`POST /applications/{applicationRef}/activity-rectification-requests` | 双认证仍有效；责任指定有效；读取最小认证摘要 | `activity_review`及申请当前摘要 | 复核/补正追加；版本检查；审计；非责任人不得形成最终结论 | `REVIEWER_NOT_CURRENT`、`CERTIFICATION_GATE_FAILED`；R模块11、02§2/5、04§10 |
| API-ADM-004 食品摊贩专项确认 | E；活动准入 | 当前活动审核责任人；活动/商户 | `POST /applications/{applicationRef}/vendor-special-confirmations` | MAT-ACT-005或其他不明确匹配触发事实 | 专项确认历史及当前有效摘要 | 追加多条历史，当前唯一；幂等键；审计 | `SPECIAL_CONFIRMATION_NOT_APPLICABLE`、`REVIEWER_NOT_CURRENT`；R模块12、02§3、02A§4.6、04§11 |
| API-ADM-005 作出参加决定 | E；活动准入 | 当前活动审核责任人；活动/商户 | `POST /applications/{applicationRef}/participation-decisions` | 当前有效责任人、认证复检、申请/专项前置满足 | 参加决定外部引用和当前摘要 | 决定追加，最多一条当前有效；幂等键、申请版本检查、审计/待办 | `DECISION_PRECONDITION_FAILED`、`REVIEWER_NOT_CURRENT`；R模块13、02§2/8、04§12 |
| API-ADM-006 准入受控查询与认证重新检查 | I；活动准入 | 现场履约、归档公开模块；内部受控调用 | `AdmissionReadModelQuery(applicationRef, marketRef, purpose)`；`AppendCertificationRecheckCommand(applicationRef, marketRef, trigger)` | 前者只读；后者仅在履约前或资格变化等正式检查节点执行，并先经受控认证摘要查询 | 前者返回允许参加、受影响状态和最小摘要；后者追加`application_certification_check`结果 | 查询只读；重新检查只追加门禁事实，不改平台认证；调用目的、事务内必要审计分开记录 | `ADMISSION_NOT_CURRENT`、`SCOPE_DENIED`；DATABASE§7.1/10、04§20 |

### 12.6 `API-ONS-*`（7个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-ONS-001 分配摊位 | E；现场履约 | 主办方管理员/获授权工作人员；活动 | `POST /markets/{marketRef}/booth-assignments` | 当前允许参加决定及摊位可用；必要资格重新检查 | `booth_assignment`当前摘要 | 分配追加；幂等键；活动内唯一当前分配和版本控制；审计 | `ADMISSION_NOT_CURRENT`、`BOOTH_CONFLICT`；R模块14、03 F10、04§13 |
| API-ONS-002 调整或释放摊位 | E；现场履约 | 主办方管理员/获授权工作人员；活动 | `POST /booth-assignments/{assignmentRef}/adjust`；`POST /booth-assignments/{assignmentRef}/release` | 当前分配和调整理由有效 | 后续摊位分配事实 | 原分配保留；追加动作；版本冲突和审计 | `ASSIGNMENT_NOT_ACTIVE`；R模块14、02A MAT-PERF-001、04§13 |
| API-ONS-003 记录签到或有依据补记 | E；现场履约 | 获授权主办方工作人员；活动 | `POST /booth-assignments/{assignmentRef}/check-ins`；`POST /check-ins/{checkInRef}/supplements` | 摊位、决定和现场资格适用；补记有来源与理由 | `on_site_checkin`及补充事实 | 签到唯一性、补记追加；幂等键；审计 | `CHECKIN_NOT_ALLOWED`、`DUPLICATE_CHECKIN`；R模块15、02A MAT-PERF-002、04§14 |
| API-ONS-004 记录现场巡查 | E；现场履约 | 获授权主办方工作人员；活动 | `POST /markets/{marketRef}/inspections` | 活动现场范围及客观事实输入 | `on_site_inspection`、证据引用及可能整改触发摘要 | 巡查和证据链接追加；幂等键；审计 | `ONSITE_SCOPE_DENIED`、`EVIDENCE_NOT_ALLOWED`；R模块16、03 F12、04§15 |
| API-ONS-005 发起整改要求 | E；现场履约 | 获授权主办方人员；活动/商户 | `POST /inspections/{inspectionRef}/rectification-tasks` | 巡查事实支持整改；明确缺口、责任和最迟业务节点 | `rectification_task`和待办摘要 | 整改要求追加；幂等键；审计；通知失败不回滚 | `RECTIFICATION_NOT_JUSTIFIED`；R模块17、02A MAT-PERF-004、04§16 |
| API-ONS-006 提交整改说明和证据 | E；现场履约 | 食品商户；自身整改任务 | `POST /rectification-tasks/{taskRef}/submissions` | 有效整改任务；最小相关说明/证据 | `rectification_submission`摘要，仍非关闭 | 提交和文件链接追加；幂等键；审计；不得自动关闭 | `TASK_NOT_SUBMITTABLE`、`FILE_SCOPE_DENIED`；R模块17、02A MAT-PERF-005/006、04§16 |
| API-ONS-007 人工复查并关闭或继续整改 | E；现场履约 | 获授权主办方人员；活动/商户 | `POST /rectification-tasks/{taskRef}/rechecks` | 任务当前状态、证据和人工复查范围符合 | `rectification_recheck`、关闭或继续整改当前摘要 | 复查追加；乐观锁防止并发关闭；商户/AI不得关闭；审计、待办 | `RECHECK_NOT_ALLOWED`、`CONCURRENCY_CONFLICT`；R模块17、02§3、02A MAT-PERF-007、04§16 |

### 12.7 `API-PUBLIC-*`（4个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-PUBLIC-001 形成正常完成或最小归档 | E；归档与公开 | 主办方管理员；本组织活动 | `POST /markets/{marketRef}/closures/normal-completion`；`POST /markets/{marketRef}/closures/minimal-archive` | 活动事实结束；结束检查区分关键未关闭异常 | `activity_closure_archive`及当前归档质量摘要 | 归档/迁移追加；幂等键；版本检查；最小归档不可覆写为正常完成；审计 | `CLOSURE_PRECONDITION_FAILED`；R模块18、02§9、04§17 |
| API-PUBLIC-002 配置公开展示 | E；归档与公开 | 主办方管理员；本组织活动/商户/摊位 | `POST /markets/{marketRef}/public-display-configs` | 已有适用公开依据和最小字段；活动结束后默认收缩规则适用 | `public_display_config`当前摘要 | 配置和依据追加；幂等键；版本检查；审计 | `PUBLIC_BASIS_MISSING`、`SCOPE_DENIED`；R模块19、02§6/9、02A MAT-ACT-009、04§18 |
| API-PUBLIC-003 发布、撤回、收缩或继续公开 | E；归档与公开 | 主办方管理员；本组织公开配置 | `POST /public-display-configs/{configRef}/publish`；`POST /public-display-configs/{configRef}/withdraw`；`POST /public-display-configs/{configRef}/shrink`；`POST /public-display-configs/{configRef}/continue` | 当前配置、公开依据及适用活动阶段有效 | 配置当前视图和投影刷新请求摘要 | 每次公开动作追加；幂等键；乐观锁；审计；不改内部事实 | `PUBLIC_ACTION_NOT_ALLOWED`；R模块1/19、03 F15、04§18 |
| API-PUBLIC-004 查询或重建公开投影 | I；归档与公开 | 公开读取入口；内部受控调用 | `PublicProjectionQuery(configRef, marketRef)`；`RebuildPublicProjectionCommand(configRef)` | 前者只读有效公开配置对应投影；后者仅在有效公开配置或其依据变化后执行，且不产生业务结论 | 最小`public_projection`或重建结果摘要 | 查询不写入；重建可重复、版本化，并记录系统审计；同步或异步未定 | `PROJECTION_UNAVAILABLE`、`NOT_PUBLIC`；ARCH§7/10、DATABASE§9/11 |

### 12.8 `API-SUP-*`（6个操作组）

| 编号和名称 | 类型／模块 | 允许参与者／范围 | 方法与路径候选 | 前置条件／请求摘要 | 响应摘要／主要对象 | 历史、幂等、并发、审计 | 错误类别／正式依据 |
|---|---|---|---|---|---|---|---|
| API-SUP-001 登记文件元信息与受控上传完成 | E；横切支撑 | 已获对应业务用例授权的参与者；适用业务范围 | `POST /files/upload-intents`；`POST /files/{fileRef}/complete` | 业务用途、材料规则和类型化关联父事实已校验；上传方式未定 | `file_metadata`和认证材料、活动材料、巡查证据、整改材料或归档材料的受控关联结果 | 元信息/链接追加；幂等键；完整性与大小校验；事务内必要审计 | `FILE_PURPOSE_DENIED`、`FILE_VALIDATION_FAILED`；ARCH§6/12、DATABASE§7.1/9 |
| API-SUP-002 预览或下载文件 | E；横切支撑 | 有权业务参与者；关联业务范围 | `GET /files/{fileRef}/preview`；`GET /files/{fileRef}/download` | 每次重新校验关联业务事实、角色和范围 | 受控内容流或短暂交付结果；不返回存储地址 | 只读；记录访问审计；文件ID不是授权凭据 | `FILE_NOT_AVAILABLE_OR_FORBIDDEN`；02§5/7、DATABASE§9 |
| API-SUP-003 查询通知、待办与处理标记 | E；横切支撑 | 已认证账户；自身/授权活动 | `GET /me/notifications`；`GET /me/todos`；`POST /todos/{todoRef}/acknowledge` | 接收人或责任范围匹配 | `notification`、`todo_item`最小摘要 | 通知失败独立留存；处理标记追加或受控当前更新；审计 | `SCOPE_DENIED`；R模块20、02§10、DATABASE§10 |
| API-SUP-004 查询审计、资源限定历史与受控更正 | E；横切支撑 | 对应对象的有权参与者；适用范围 | `GET /organizer-certification-submissions/{submissionRef}/history`；`GET /certification-submissions/{submissionRef}/history`；`GET /applications/{applicationRef}/history`；`GET /rectification-tasks/{taskRef}/history`；`GET /closures/{closureRef}/history`；`GET /public-display-configs/{configRef}/history`；`POST /organizer-certification-submissions/{submissionRef}/correction-requests`；`POST /certification-submissions/{submissionRef}/correction-requests`；`POST /applications/{applicationRef}/correction-requests`；`POST /rectification-tasks/{taskRef}/correction-requests`；`POST /closures/{closureRef}/correction-requests`；`POST /public-display-configs/{configRef}/correction-requests`；`POST /organizer-certification-submissions/{submissionRef}/correction-confirmations`；`POST /certification-submissions/{submissionRef}/correction-confirmations`；`POST /applications/{applicationRef}/correction-confirmations`；`POST /rectification-tasks/{taskRef}/correction-confirmations`；`POST /closures/{closureRef}/correction-confirmations`；`POST /public-display-configs/{configRef}/correction-confirmations` | 仅04§22列明对象和责任；原事实可证明错误或新证据 | `audit_log`最小视图、资源限定模块历史、`correction_record` | 查询只读；更正追加原/后续类型化关联；版本/权限审计；无万能历史或更正端点 | `CORRECTION_NOT_ALLOWED`、`HISTORY_SCOPE_DENIED`；R模块21、04§22、DATABASE§7.1/8 |
| API-SUP-005 事务内审计与事务后支持安排契约 | I；横切支撑 | 任一数据所有模块；内部受控调用 | `RecordRequiredAudit(event)`；`SchedulePostCommitSupport(event)` | 前者与业务事实在同一事务内完成；后者仅在事务成功提交后接收最小事件与范围，不接收跨模块写命令 | 必要审计记录；待办/通知投递意图或失败记录 | 审计不替代业务历史；HUMAN/SYSTEM/AI来源区分；事务后通知失败不回滚 | `SUPPORT_EVENT_REJECTED`；ARCH§12、DATABASE§8/10 |
| API-SUP-006 查询文件元信息与受控处置 | E；横切支撑 | 有权业务参与者；关联业务范围 | `GET /files/{fileRef}`；`POST /files/{fileRef}/disposals` | 查询、失效或错误上传处置均重新校验类型化业务关联、用途和范围 | 最小`file_metadata`、受控关联结果或处置记录摘要 | 查询只读；处置追加理由、责任和时间，不物理删除或覆盖业务历史；事务内审计 | `FILE_NOT_AVAILABLE_OR_FORBIDDEN`、`FILE_DISPOSAL_NOT_ALLOWED`；02A§7、DATABASE§9/12 |

## 13. 三个关键时序图

### 13.1 双认证提交、AI辅助和平台人工审核

```mermaid
sequenceDiagram
    participant FE as Vue前端
    participant API as API入口
    participant Scope as 身份与范围校验
    participant Cert as 商户注册与平台认证模块
    participant Files as 私有文件适配器
    participant AI as AI适配器
    participant Audit as 事务内审计/事务后待办
    participant Reviewer as 平台认证审核员（最终责任）
    FE->>API: 提交主体或经营资质材料（业务动作）
    API->>Scope: 解析身份、商户自身范围和用途
    Scope-->>API: 允许或最小化拒绝
    API->>Cert: 提交认证用例
    Cert->>Files: 受控关联材料版本
    Cert->>AI: 发起可选辅助任务（最小必要材料）
    AI-->>Cert: 辅助结果或失败/低置信度
    Cert->>Audit: 事务内追加提交、AI状态和必要审计
    Cert->>Audit: 提交后安排人工待办
    Audit-->>Reviewer: 通知/待办（失败不回滚）
    Reviewer->>API: 人工审核、补正或形成结论
    API->>Scope: 复核平台责任范围
    API->>Cert: 人工审核用例
    Cert->>Audit: 事务内追加人工结论、分维状态迁移和必要审计
```

### 13.2 活动申请、复核、专项确认和参加决定

```mermaid
sequenceDiagram
    participant FE as Vue前端
    participant API as API入口
    participant Scope as 身份与范围校验
    participant Admission as 活动准入模块
    participant Cert as 认证摘要受控查询
    participant Files as 文件适配器
    participant AI as AI适配器（仅辅助）
    participant Audit as 审计/待办支撑
    participant Reviewer as 当前活动审核责任人（最终责任）
    FE->>API: 提交活动申请与专项材料引用
    API->>Scope: 校验商户自身、活动和公开外范围
    API->>Admission: 提交申请并形成认证检查事实
    Admission->>Cert: 读取两项当前有效最小认证摘要
    Cert-->>Admission: 最小摘要或门禁失败
    Admission->>Files: 受控关联活动专项材料版本
    Files-->>Admission: 允许的材料关联结果
    Admission->>Audit: 事务内追加申请和必要审计
    Admission->>Audit: 提交后安排复核待办
    Audit-->>Reviewer: 分配复核待办
    Reviewer->>API: 活动级复核；必要时专项确认
    API->>Scope: 校验活动授权和当前责任指定
    API->>Admission: 复核/专项确认用例
    Admission->>AI: 可选材料辅助，不形成结论
    AI-->>Admission: 辅助结果或人工降级信息
    Reviewer->>API: 作出参加决定
    API->>Admission: 再查认证与前置，追加决定
    Admission->>Audit: 事务内审计；提交后待办和通知意图
```

### 13.3 巡查、整改提交、人工复查和关闭/继续整改

```mermaid
sequenceDiagram
    participant FE as Vue前端
    participant API as API入口
    participant Scope as 身份与范围校验
    participant Onsite as 现场履约模块
    participant Files as 文件适配器
    participant AI as AI适配器（仅辅助）
    participant Audit as 审计/待办支撑
    participant Human as 获授权主办方人员（人工复查责任）
    FE->>API: 记录巡查事实与必要证据
    API->>Scope: 校验活动授权、商户和现场范围
    API->>Onsite: 巡查用例
    Onsite->>Files: 受控保存证据引用
    Onsite->>AI: 可选辅助，不形成业务结论
    AI-->>Onsite: 辅助结果或人工降级信息
    Onsite->>Audit: 事务内追加巡查和必要审计
    Onsite->>Audit: 提交后安排整改待办
    Human->>API: 发起整改要求
    API->>Onsite: 创建整改任务（非自动结论）
    FE->>API: 商户提交整改说明和证据
    API->>Scope: 校验商户自身及任务范围
    API->>Onsite: 追加整改提交
    Onsite->>Audit: 提交后创建人工复查待办
    Human->>API: 人工复查并选择关闭或继续整改
    API->>Scope: 复核活动授权
    API->>Onsite: 追加复查与当前结果
    Onsite->>Audit: 事务内审计；提交后通知意图；AI/商户不能关闭
```

## 14. 模块化单体内部契约与AI Service集成边界

内部契约不是网络微服务接口，也不授权任意模块读写。它们是明确应用命令、受控查询或只读摘要边界；调用方仍在同一后端入口上下文中携带已验证的最小范围和调用目的。

| 内部契约类别 | 候选契约 | 提供模块 → 消费模块 | 不可越过的边界 |
|---|---|---|---|
| 事务内应用命令 | `AppendCertificationRecheckCommand(...)`、`RecordRequiredAudit(event)`、`RebuildPublicProjectionCommand(configRef)` | 活动准入／横切支撑／归档公开 → 受控内部调用方 | 重新检查只追加认证检查事实；必要审计与业务事实同事务；投影重建不改变内部业务结论。 |
| 事务后支持安排 | `SchedulePostCommitSupport(event)` | 横切支撑 → 受控内部调用方 | 仅在原业务事务成功提交后安排待办或通知；失败独立记录，绝不回滚业务事实。 |
| 受控查询 | `CertificationSummaryQuery(...)`、`AdmissionReadModelQuery(...)` | 平台认证／活动准入 → 活动准入、现场履约、归档公开 | 只返回目的所需最小摘要；活动准入不得读取平台认证原件、AI详情、跨活动申请或跨租户事实。 |
| 只读摘要 | `PublicProjectionQuery(...)` | 归档公开 → 公开入口 | 游客读取只来自公开投影；查询只读，投影不回写为内部事实，不作为审核或归档结论来源。 |

任何跨模块写入都必须转换为拥有模块的明确应用命令。认证模块不能写参加决定，活动准入不能写平台认证，现场履约不能改归档结果，横切支撑不能形成业务最终结论。

### 14.1 Java ↔ Python AI Service受控HTTP REST边界

1. Python AI Service只能通过明确的AI处理或客服Tool HTTP接口调用Java后端；Java校验调用方服务身份、原始用户身份、平台/组织或租户、活动、商户和材料范围，并返回完成当前任务所需的最小数据。
2. Python不得直接连接、读取或修改Java核心MySQL表，不重复实现RBAC、多租户、活动授权或商户归属，也不得因LLM输出绕过Java服务端授权。
3. Java负责把文件、结构化字段和受控业务查询作为最小输入传给Python；Python返回OCR/LLM/RAG/Agent辅助结果、失败或低置信度信息。辅助结果必须回到Java受控用例留痕，不能直接形成认证、参加决定、整改关闭或其他最终业务事实。
4. Tool Calling只允许调用已登记的只读或受控业务工具；工具的身份、范围、目的、参数、结果和失败均须审计，具体接口清单、服务间认证、超时、重试和版本兼容性为`[待确认]`。

## 15. 22模块追踪、风险与待确认事项

### 15.1 正式22模块追踪

| 正式模块 | 主要API操作编号 |
|---|---|
| 1 公共浏览 | API-PUB-001—002、API-PUBLIC-004 |
| 2 平台登录与身份入口 | API-IAM-001 |
| 3 主办组织准入与治理 | API-ORG-001—003 |
| 4 主办方人员与活动责任 | API-IAM-002—004、API-ORG-005 |
| 5 食品市集管理 | API-ORG-003—005 |
| 6 商户平台注册 | API-CERT-001—002 |
| 7 商户主体认证 | API-CERT-003、005—008 |
| 8 商户经营资质认证 | API-CERT-004—008 |
| 9 AI材料辅助 | API-CERT-005、API-CERT-008 |
| 10 活动申请 | API-ADM-001—002、006 |
| 11 活动级复核 | API-ADM-003、006 |
| 12 食品摊贩专项确认 | API-ADM-004 |
| 13 参加决定 | API-ADM-005—006 |
| 14 摊位管理 | API-ONS-001—002 |
| 15 现场签到 | API-ONS-003 |
| 16 现场巡查 | API-ONS-004 |
| 17 整改闭环 | API-ONS-005—007 |
| 18 活动完成与归档 | API-PUBLIC-001 |
| 19 公开展示管理 | API-PUBLIC-002—004 |
| 20 通知与待办 | API-SUP-003、005 |
| 21 审计与历史 | API-SUP-004—005、API-SUP-006 |
| 22 多租户隔离 | API-IAM-001—004及所有受控、文件和公开操作 |

### 15.2 主要风险控制

| 风险 | 本设计控制 |
|---|---|
| 客户端绕过正式状态 | 只公开业务动作；入口拒绝任意`newStatus`和跨模块写入。 |
| 平台/活动/现场责任混合 | 每个命令映射唯一数据所有模块及最终人工责任；当前活动责任指定另于组织模块维护。 |
| 公开接口泄露内部事实 | 游客只能查询`public_projection`，错误与文件路径同样最小披露。 |
| 并发重复形成事实 | 乐观锁、当前唯一约束、业务编号与幂等键协同；追加历史不被覆盖。 |
| AI或通知影响结论 | AI失败可人工继续，通知失败不回滚；均不代表最终结论。 |
| 文件访问变成存储链接授权 | 每次预览/下载重新校验业务范围，文件ID/存储地址不授予访问。 |
| 历史更正变成万能重开 | 资源限定的提出/确认路径、责任角色和后续事实关联；原事实保留。 |

### 15.3 待确认事项

以下事项明确保留，本文不猜测或预先批准：

1. JWT Access/Refresh的传输载体、TTL、刷新轮换、撤销/黑名单、算法、密钥注入与轮换；
2. API版本前缀最终形式及版本演进策略；
3. 外部业务标识的生成方式、格式与防枚举策略；
4. 乐观锁版本字段的传递方式；
5. 幂等键传递位置、冲突规则和保留时长；
6. 文件上传方式、大小上限、内容检查和受控交付方式；
7. 各业务列表允许的过滤/排序集合；分页参数已由本轮候选固定为 pageNum/pageSize=1/10、pageSize最大100；
8. AI任务查询采用轮询、订阅或其他方式；
9. Python AI Service的版本、服务间认证、OCR/DeepSeek及其他LLM、Embedding/RAGFlow/向量存储、Tool HTTP接口、超时/重试和数据保留；
10. 公开投影采用同步或异步更新实现；
11. 各现有字符串错误标识到整数 code 的逐项登记值、文案版本管理和 API freeze 后兼容流程；编码结构已由本轮正式合同固定；
12. OpenAPI的生成时机、来源和审查方式。

上述项目中的任何数值均为`[待确认]`，不应由本文正式批准推断为已批准实施细节。当前未出现必须先修改ARCHITECTURE或DATABASE、无法确定数据所有模块、无法分离公开与内部事实、必须绑定具体文件存储产品或必须先作重大API取舍的阻断事项。

## 16. 结论与后续边界

`docs/API.md`版本1.0同版本技术基线替换已正式批准，继续保留REST风格HTTP API和JSON首版方向，围绕42个必要操作组明确正式业务用例、服务端范围校验、模块所有权、追加历史、幂等/并发与最小披露边界；AI辅助结果人工纠正由`API-CERT-008`通过商户注册与平台认证模块应用用例追加，横切支撑不直接写入AI辅助结果；Java↔Python AI Service仅通过新增的受控集成边界协作，不扩展正式业务操作组；其中保持78条外部HTTP方法/路径候选和7个具名Java内部契约，操作组不等同于实际HTTP接口数。

本轮新增的`Result<T>`、整数错误码、`X-Request-Id`与pageNum/pageSize合同已经 Chat 最终独立复核 A 和项目负责人正式批准，并于 2026-08-19 正式生效、冻结；它不删除上述旧正式批准历史，不改变78条方法/路径候选、角色、范围、状态、数据所有权或安全结论，也不构成实际OpenAPI或工程实现完成。`OPENAPI_FUTURE_SYNC_REQUIRED=YES`。

当前不存在阻断SECURITY专项设计的API问题。SECURITY同版本技术基线替换已与本文共同完成Chat独立审查A和用户正式批准；OpenAPI和工程实现仍未启动，仍须后续独立处理。
