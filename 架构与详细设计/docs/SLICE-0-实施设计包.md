# Slice 0 实施设计包

> 文档版本：`1.0`
>
> 文档状态：`正式批准 / 正式生效`
>
> 正式批准日期：`2026-08-14`
>
> Chat独立审查：`A`
>
> 设计批准：`PASS`
>
> OPEN_DECISIONS：`NONE`
>
> OWNED_DEFECT：`0`
>
> BLOCKERS：`NONE`
>
> BACKEND_IMPLEMENTATION_AUTHORIZED：`YES`
>
> FRONTEND_IMPLEMENTATION_AUTHORIZED：`NO`
>
> 本文件是经 Chat 独立审查批准的 Slice 0 实施级设计合同，是 Slice 0 后端实现的直接工程依据；它不修改或替代上位正式 REQUIREMENTS、ARCHITECTURE、DATABASE、API、SECURITY 基线。若未来发生上位正式基线变化，必须重新进行影响分析和变更控制。
>
> 本文件不创建 Controller、Service、Mapper、Flyway 或测试实现代码，不执行数据库、构建、启动和 Git 写操作。

> **2026-08-19 正式批准/冻结修订说明（变更标识：NEW_CHANGE_CANDIDATE）**
>
> - `OLD_FORMAL_BASELINE`：2026-08-14 正式批准、正式生效的 Slice 0 设计合同；上述历史批准记录完整保留。
> - `CURRENT_CHANGE_STATUS`：`FORMALLY_APPROVED_AND_FROZEN`；`CHAT_INDEPENDENT_REVIEW=A`；`FORMAL_APPROVAL=PASS`；`FORMAL_FREEZE=PASS`；项目负责人已正式批准。
> - `CURRENT_CHANGE_SCOPE`：仅同步统一 `Result<T>`、响应头 `X-Request-Id`、`pageNum/pageSize` 分页和后续 OpenAPI 更新要求。
> - 本变更已正式批准并冻结，不改变 Slice 0 业务、安全、租户、数据库、事务、审计、通知和既有实施授权边界。
> - 本文件中的旧 OpenAPI YAML 继续作为 `OLD_FORMAL_BASELINE` 历史证据原样保留；实际 OpenAPI 实现本轮未修改。后续必须据 2026-08-19 新正式合同重新生成并校验实际 OpenAPI，旧 YAML 不得继续作为新实现合同。

## 0. 范围、依据与边界

### 0.1 本轮范围

Slice 0 正式主题为“平台、身份与租户基础”，本候选包只覆盖：

- `IAM`：身份进入后的当前受控上下文、固定角色解析、失效访问阻断；
- `ORG-STAFF`：组织成员授权/撤回、活动授权、逐场活动审核责任人指定基础；
- `TENANT`：组织作为租户隔离边界的统一服务端门禁；
- `NOTICE`：系统内通知、责任待办、处理标记和提交后支持安排基础；
- `AUDIT`：关键授权、责任、访问拒绝、待办和上下文事件的追加审计基础。

不在本轮物理化组织认证、市集生命周期、商户、申请、认证材料、文件、现场、归档、公开投影或其他 Slice 1—5 业务表。

### 0.2 采用的正式依据

| 依据 | 本候选包承接的内容 |
|---|---|
| `需求分析/docs/requirements/baseline/05-功能模块与MVP需求.md` §6、§8、§24—§26 | IAM、组织人员与责任、通知、审计、租户的正式 FR、角色、边界和验收方向 |
| `需求分析/docs/requirements/baseline/06-MVP优先级与实施切片.md` §5.3、§7 | 横切能力从 Slice 0 开始；A/B 组织边界、当前范围、责任指定和关键留痕的完成标准 |
| `架构与详细设计/docs/ARCHITECTURE.md` §6—§7、§12—§13、§17 | 模块化单体、`mapper/`、MySQL 唯一事实源、Redis 仅热点缓存、责任域和事务后通知边界 |
| `架构与详细设计/docs/DATABASE.md` §3.2、§4—§6、§8、§10—§15 | 数据所有权、组织/活动范围键、当前视图与追加历史、事务/并发/索引/迁移原则 |
| `架构与详细设计/docs/API.md` §1—§4、§6、§11—§12 | `/api/v1` 候选前缀、服务端范围裁决、IAM、通知/待办、内部审计/提交后支持契约 |
| `架构与详细设计/docs/SECURITY.md` §3—§6、§12—§14 | JWT Access/Refresh 方向、默认拒绝、固定角色、活动责任实时复核、错误最小披露和审计 |
| 当前工程 `backend/src/main/resources/db/migration/V1__create_identity_account_role_foundation.sql` | 已有三表身份基础和五个已批准角色 |
| 当前工程 `backend/src/main/java/com/zcx/domain/entity/identity/*`、`backend/src/main/java/com/zcx/mapper/identity/*` | 当前使用 MyBatis-Plus `BaseMapper`、`domain.entity.identity` 和 `mapper.identity` 的实际基线 |

### 0.3 已确认的工程事实

- Java 21、Spring Boot 3.5.16、Spring Security 依赖、MyBatis-Plus 3.5.17、Flyway、MySQL、Redis 热点缓存方向已存在于当前后端基线。
- 当前 V1 创建 `user_account`、`business_role`、`account_role`，并只种子化 `PLATFORM_ADMIN`、`PLATFORM_CERT_REVIEWER`、`ORGANIZER_ADMIN`、`ORGANIZER_STAFF`、`FOOD_MERCHANT` 五个角色。
- 当前没有可复用的业务 Controller、Service、Slice 0 Mapper；当前 Identity Entity/Mapper 是最小持久化骨架。
- `account_role` 是授予/撤销历史，不携带组织、活动或租户字段；组织成员、活动授权和逐场责任不能塞入该表。

### 0.4 硬边界

1. 不新增 `TENANT`、`ACTIVITY_REVIEWER`、`AUDIT_ADMIN` 或其他系统角色。
2. 当前活动审核责任人是逐场指定的既有主办方角色，不是角色表中的新角色。
3. 不把 JWT 声明、客户端 `tenantId`、客户端自报角色或 Redis 命中当作最终授权事实。
4. 不新增独立 Repository 层；持久层通过 `mapper/`，复杂查询使用 Mapper XML。
5. 不引入 Spring Session、Redis Session、消息队列、分布式锁、Outbox 或其他未批准基础设施。
6. 不提供万能状态修改、万能更正、万能审计查询或跨租户查询。

---

# A. 技术实施方案

## A.1 Slice 0 的应用边界

### A.1.1 Controller 候选边界

Controller 只负责 HTTP 绑定、协议级校验、已认证主体读取、调用应用服务和返回 OpenAPI 允许的响应；不直接拼 SQL，不决定组织/活动/责任授权，不直接写审计。

| Controller 候选 | 本轮承接的接口 | 明确不负责 |
|---|---|---|
| `IdentityAuthController` / `IdentityContextController` | `POST /auth/login`、`POST /auth/refresh`、`POST /auth/logout`、`GET /me/context` | 不接受角色、组织、活动或 `tenantId` 参数；不直接判断权限；不把 Refresh Token 放入 JSON |
| `OrganizerMemberController` | 查询本组织成员、建立成员关系、撤回成员关系 | 不修改 `account_role`；不赋予新角色；不跨组织搜索账户 |
| `MarketAuthorizationController` | 授予/撤回指定市集的活动授权 | 不指定活动最终审核责任；不改变市集生命周期 |
| `ActivityReviewerAssignmentController` | 沿用 `API-ORG-005` 的 `POST /markets/{marketRef}/reviewer-assignments` | 不创建角色；不替平台作认证结论或参加决定 |
| `NoticeController` | `GET /me/notifications`、`GET /me/todos`、`POST /todos/{todoRef}/acknowledge` | 不依据通知直接改变业务状态；不让客户端转派无权待办 |
| `AuditHistoryController` | 成员授权、活动授权、责任指定的三个资源限定历史查询路径 | 不新增 `/audit/all`、`/corrections` 等万能入口；不按客户端传入的目标类型扩大查询 |

`POST /markets/{marketRef}/reviewer-assignments` 来源于当前 `API.md` 的 `API-ORG-005` 候选路径；它在 Slice 0 只细化“责任指定”这一基础动作，不把市集生命周期动作带入本 Slice。

### A.1.2 Service 候选边界

服务方法以用例表达，负责跨字段校验、当前状态/有效期校验、范围裁决、事务和横切协作。接口/实现是否拆分留给代码任务；不为每个服务机械创建空接口。

| Service/应用能力候选 | 所有权与职责 |
|---|---|
| `AuthenticationService` | 验证登录凭据、五类角色的固定当前上下文、签发/刷新/退出 Access/Refresh；按本包规定的 Cookie、轮换、撤销和 MySQL 会话事实执行 |
| `CurrentContextService` | 从已验证账户和 MySQL 正式关系解析当前固定角色、组织、活动授权和当前责任摘要；处理上下文缺失/歧义 |
| `ScopeGuard` | 以操作所需维度裁决平台、组织/租户、活动、商户自身或公开范围；所有读写入口共用，不接受客户端范围声明 |
| `OrganizerStaffService` | 组织成员授予/撤回、成员有效期和组织范围；不改业务角色表 |
| `MarketAuthorizationService` | 组织成员在指定活动的协助范围授予/撤回；验证成员、组织、活动一致性 |
| `ActivityReviewerAssignmentService` | 在本组织内指定/变更当前活动审核责任人；验证既有角色、成员关系和活动授权；保存责任历史 |
| `NoticeService` / `TodoService` | 关键责任待办在业务事务内可靠落库；通知在提交后独立投递；提供查询、读取/处理标记；通知不是业务事实 |
| `RequiredAuditService` | 在业务事务内追加必要审计；失败时使要求审计的业务事务失败，不吞异常 |
| `PostCommitSupportService` | 事务提交后接收已提交事实和 `todoRef`，只负责通知创建/投递；失败独立记录，绝不向原业务事务抛回滚异常 |
| `IdempotencyGuard` | 绑定调用者、当前范围、动作和请求语义；同键同语义重放原结果，同键异语义拒绝 |

### A.1.3 Mapper 边界

现有 `UserAccountMapper`、`BusinessRoleMapper`、`AccountRoleMapper` 继续复用。Slice 0 只候选增加以下 `mapper/` 接口，不增加 Repository：

- `OrganizerMemberMapper`；
- `MarketAuthorizationMapper`；
- `ActivityReviewerAssignmentMapper`；
- `OrganizerMapper`、`FoodMarketMapper`（只做范围锚点解析，不承接组织认证/市集生命周期）；
- `AuthRefreshTokenMapper`（Refresh Token 轮换和会话撤销事实）；
- `NotificationMapper`；
- `TodoItemMapper`；
- `AuditLogMapper`。

单表基础 CRUD 可使用 MyBatis-Plus；以下查询应使用显式 Mapper SQL/XML，且必须先套范围条件：

1. 当前有效角色：账户、`effective_at`、`revoked_at`、角色有效性；
2. 当前组织成员：`organizer_id`、账户、有效期、当前标记；
3. 当前活动授权：`organizer_id`、`market_id`、成员、当前标记；
4. 当前活动责任：`market_id`、当前标记；
5. 我的通知/待办：接收人或责任人、组织/活动范围、处理状态、分页；
6. 审计：目标引用、范围键、时间、结果类别，且返回字段最小化；三个历史路径必须由资源引用和范围条件共同定位。

禁止 `SELECT *`、无范围的分页/count、通过客户端传入的 `tenantId` 拼接条件以及循环逐条查询。

## A.2 JWT 认证与授权边界

### A.2.1 请求处理顺序

受控请求按以下顺序进入应用：

1. `/auth/login`、`/auth/refresh`、`/auth/logout` 是认证专用路径；其余受控请求由 Spring Security 认证过滤器读取 Access Token。缺失、签名无效、过期、撤销或无法可信验证时返回 `401 UNAUTHENTICATED`。
2. 只从已验证 Token 建立 `accountId` 和认证元数据；不把 Token 中的角色、组织、活动、责任人和租户声明当作最终授权事实。
3. 从 MySQL 回源读取账户状态、五个固定角色、当前角色授予/撤销、组织成员、活动授权和当前责任指定；Redis 命中只能作可失效缓存优化。
4. 为当前请求建立最小 `AccessScope`：`platform`、`organizer`、`market`、`merchant-self` 或 `public` 中实际需要的维度；不建立一个默认“全局租户”范围。
5. 目标对象查询把范围条件放在定位条件中，再执行业务过滤、排序、分页和计数。
6. 用例服务再次校验对象归属、当前关系、业务前置和最终责任；必要审计与业务事实在同一 MySQL 事务内写入。
7. 关键责任待办在业务事实事务内写入；事务提交后只安排通知投递。通知支持失败不回滚已提交业务事实或已提交关键待办。

### A.2.2 登录、Access Token、Refresh Token 与退出

Slice 0 必须支持五个既有角色分别登录，并为每次登录建立一个不可切换的固定当前上下文。登录成功不是“只验证密码”：服务端必须在同一认证事务中确认账户状态、一个当前有效的五角色授予以及可确定的当前范围；无法确定时返回中性认证失败，不自动按数据库排序选择上下文。

#### A.2.2.1 最小认证流程

| 动作 | 最小实施合同 | 成功/失败边界 |
|---|---|---|
| `POST /auth/login` | 校验 `loginIdentifier`、密码、账户状态和 `account_role`；解析固定上下文；创建一个 `token_family_ref`，签发 Access JWT 和 Refresh JWT；Refresh 仅通过 `HttpOnly` Cookie 返回 | 成功 `200`；凭据错误、账户不可用、角色不在五角色种子或上下文缺失/歧义统一 `401 AUTHENTICATION_FAILED`，不泄露账户/角色/组织存在性 |
| Access Token | 仅接受 `Authorization: Bearer <JWT>`；使用 `RS256`，RSA 密钥至少 2048 bit，JWT Header 必须有 `kid`。固定声明为 `iss`、`aud`、`sub=accountRef`、`jti`、`sid=token_family_ref`、`iat`、`exp`、`token_use=access`，Access TTL 为 15 分钟；角色、组织、活动、责任声明即使存在也不是授权事实 | 每个受控请求验证签名、`kid`、时间、类型和 `sid` 的 MySQL 活跃会话事实，再回源校验当前角色/成员/活动授权/责任；不把 Redis 当会话或撤销事实 |
| `POST /auth/refresh` | 读取 `refresh_token` Cookie 和 `X-CSRF-Token`；使用 `RS256`/必需 `kid` 验证签名、时间、类型、`jti`/`sid`，锁定 MySQL 当前 Refresh 记录，撤销旧记录并原子插入新记录；新 Access 返回 JSON，新 Refresh 继续通过 Cookie 返回 | 成功 `200`；缺失/失效/已轮换重放统一 `401 REFRESH_REJECTED`；Refresh family 绝对有效期为 7 天，轮换后的 Token 继承原 family 过期点，不能延长 family 生命周期；检测到重放时撤销整个 `token_family_ref`，不得返回新 Token |
| `POST /auth/logout` | 读取当前 Refresh Cookie/CSRF，撤销整个 `token_family_ref`，记录 `AUTH_LOGOUT`，清除 Refresh 和 CSRF Cookie；撤销后旧 Access 因 `sid` 无活跃会话而失效 | 已认证会话成功 `204`；同一会话重复退出仍为 `204`；CSRF 错误 `403 CSRF_REJECTED`，其他 Token 问题使用中性 `401` |

#### A.2.2.2 固定上下文规则

- `PLATFORM_ADMIN`、`PLATFORM_CERT_REVIEWER`：当前上下文为平台范围，组织、活动和责任引用为空。
- `ORGANIZER_ADMIN`、`ORGANIZER_STAFF`：当前上下文必须解析到一个当前有效 `organizer_member`；组织由 `organizer` 表的 MySQL 事实映射得到。Slice 0 不提供账号内切换；多个活动授权不改变当前组织上下文，目标活动仍按请求资源和 MySQL 授权实时解析。
- `FOOD_MERCHANT`：当前上下文固定为账户级商户基础上下文；由于商户业务表属于后续 Slice，不伪造组织或活动引用。
- 五个角色均可登录；同一账户存在多个当前角色或多个相互冲突的组织上下文时，返回 `401 AUTHENTICATION_FAILED`/内部 `CONTEXT_AMBIGUOUS`，不通过 Token 声明或排序选定。

#### A.2.2.3 Token 与安全参数边界

Access/Refresh 均使用 `RS256`，RSA 密钥至少 2048 bit，JWT Header 的 `kid` 必需；私钥只能由受控外部秘密配置/密钥设施注入，不得写入仓库。支持 `kid` 轮换，旧验证公钥至少保留到引用它的 Refresh family 最长有效期结束。Refresh 不进入响应 JSON、URL、前端持久化存储、日志或错误；仅存 `auth_refresh_token` 的 `token_jti`、`token_family_ref`、Token 哈希和状态事实，原文不落库。

生产环境 `refresh_token` Cookie 固定为 `HttpOnly=true`、`Secure=true`、`SameSite=Strict`、`Path=/api/v1/auth`，不设置 `Domain`；local profile 仅允许在 `localhost` 的 HTTP 开发场景将 `Secure=false`，其他属性不变。CSRF 使用 `csrf_token` Cookie 和 `X-CSRF-Token` Header 的服务器签名 double-submit Token，Token 随机量为 32 bytes，并绑定 `token_family_ref`；登录生成，Refresh 轮换时重新生成并绑定同一 family，Logout 清除。退出、Refresh 重放、账户/角色/成员/活动责任变化均可撤销或重新校验当前会话。

本候选已冻结认证链、密码学算法、密钥轮换、声明语义、TTL、Cookie、CSRF、MySQL 撤销事实、轮换和错误边界，不能再把登录链留给实现任务自行设计。

### A.2.3 角色能力矩阵（Slice 0）

| 既有角色 | Slice 0 允许 | Slice 0 禁止 |
|---|---|---|
| `PLATFORM_ADMIN` | 平台范围内的账号/越权治理和受控安全审计；查看自身平台上下文 | 代替主办方正常授权、代作活动参加决定、无具体职责读取其他租户私有材料 |
| `PLATFORM_CERT_REVIEWER` | 自身平台上下文；后续平台认证责任待办入口 | 管理组织成员、活动授权或活动最终责任 |
| `ORGANIZER_ADMIN` | 本组织成员授权/撤回、指定活动授权、逐场指定活动审核责任人、本组织通知/待办 | 其他组织数据、平台认证结论、平台固定角色授予 |
| `ORGANIZER_STAFF` | 本人当前组织/活动范围、本人待办；获授权范围内协助动作 | 授权他人、撤权、指定责任人、超活动或撤权后的新操作 |
| `FOOD_MERCHANT` | 本人账户上下文和本人通知/待办；后续业务由后续 Slice 接入 | 组织成员/活动授权管理、其他商户或组织数据 |
| 游客 | 无登录地访问已批准公开投影（不属于 Slice 0 私有接口） | 内部通知、待办、审计、组织成员、活动授权和私有对象探测 |

不新增 `ACTIVITY_REVIEWER`。活动审核责任人由 `activity_reviewer_assignment` 指向一个已有的 `ORGANIZER_ADMIN` 或当前有效、已获相应活动授权的 `ORGANIZER_STAFF` 成员；“最终责任”是该活动当前记录的责任属性，不是系统角色。

## A.3 当前角色、组织、活动范围的确定和传递

### A.3.1 当前范围解析规则

候选规则如下：

- 账户必须有一个当前可用的已批准角色；角色来自 `business_role` 与当前有效 `account_role`，不是客户端字符串。
- `ORGANIZER_ADMIN`/`ORGANIZER_STAFF` 必须存在一个当前有效的 `organizer_member`；服务端用 `organizerRef -> organizer.organizer_id` 的 MySQL 查询解析组织范围，该键同时作为租户隔离键。
- 活动操作必须先用 `marketRef -> food_market.market_id` 解析市集，并确认 `food_market.organizer_id` 等于当前 `organizer_id`；随后才检查当前有效 `market_authorization` 和对象自身归属。测试夹具只能向 MySQL 锚点表装载测试数据，不能替代生产事实源。
- 活动审核最终动作还必须有当前 `activity_reviewer_assignment`，并且被指定账户的角色、成员关系、活动授权在本次请求时仍有效。
- Slice 0 不实现账号内多角色/多组织切换。若同一账户同时出现多个无法自动确定的当前上下文，服务端返回中性 `CONTEXT_UNAVAILABLE`/`CONTEXT_AMBIGUOUS` 候选错误，阻止关键操作，转账号治理；不按数据库排序自动选一个。
- 平台角色可以有平台范围而没有组织/活动范围；食品商户在后续商户表未接入前只返回账户级最小上下文，不伪造组织或活动范围。

### A.3.2 范围传递规则

- Spring Security `SecurityContext` 只承载已验证主体；`AccessScope` 是本请求解析出的不可变最小范围对象，作为服务方法输入或受控应用上下文传递。
- Controller 不从请求体、查询参数或自定义 Header 接收可信 `tenantId`、role、organizer、market 或 reviewer 声明。
- 响应只返回用户当前有效的最小范围摘要；不列出其他租户、不返回完整授权关系、不返回凭据和 Refresh Token。
- 异步通知/待办事件只传 `eventKey`、目标类型/外部引用、最小组织/活动范围和责任账户；消费者再次校验，不沿用已过期的权限快照。

### A.3.3 外部引用与随机生成

所有对外返回或用于 API 路径的引用统一采用 `<type-prefix>_<32位小写十六进制随机值>`，不使用内部 ID、登录标识、手机号或其任何可推导值。类型前缀固定为：`acct`（账户）、`org`（组织）、`mkt`（活动）、`mem`（成员）、`authz`（活动授权）、`asg`（责任指定）、`notif`（通知）、`todo`（待办）、`aud`（审计）和 `fam`（Refresh Token family）；JWT `jti` 也使用独立的 `jti_` 前缀随机值，但不作为业务 API 引用。

新数据由 Java `SecureRandom` 生成 16 bytes，再编码为 32 位小写十六进制并拼接类型前缀。已有 `user_account` 的 `account_ref` 由 Flyway 使用 MySQL `RANDOM_BYTES(16)` 回填为 `acct_` 加 32 位小写十六进制；回填完成后才建立唯一约束并收缩为 `NOT NULL`。碰撞或格式校验失败时迁移停止，不退回内部 ID 或登录标识推导方案。

## A.4 主办方人员授权与活动审核责任人指定

### A.4.1 组织成员授权

`ORGANIZER_ADMIN` 在本组织内以目标 `accountRef` 建立一条成员资格记录。服务端必须依次确认：目标账户存在且可关联、目标不属于其他组织的冲突关系、操作者自身为本组织管理员、有效期合法。组织成员关系只表示组织成员资格，不携带额外成员范围代码；管理员/工作人员区别由既有五个固定角色决定。撤回只影响后续操作，不能删除历史或让既有审计变为无效。

成员关系不修改 `account_role`。`account_role` 只表达平台固定角色；`organizer_member` 表达账户在某组织的成员授权事实。

### A.4.2 活动授权

组织管理员为当前有效成员指定某一活动和受控事项范围。服务端同时校验：

- `marketRef` 属于操作者当前组织；
- 成员关系当前有效且同属该组织；
- 活动授权范围代码只能是 `APPLICATION_REVIEW_ASSIST` 或 `ONSITE_OPERATION_ASSIST`；
- 授权的生效/失效时间不绕过成员有效期；
- 目标对象不可通过空授权、跨组织引用或客户端 `tenantId` 创建。

撤回活动授权后，后续活动读写、文件、通知和待办处理均重新校验；已形成的审计和业务历史保留。

### A.4.3 活动审核责任指定

使用正式 `API-ORG-005` 的责任指定动作。候选处理顺序：

1. 以 `marketRef` 查询 `food_market` 锚点表并定位本组织活动；目标不存在、属于其他组织或不在范围内均返回中性结果。
2. 以 `memberRef` 定位本组织当前成员；确认其账户具有 `ORGANIZER_ADMIN` 或 `ORGANIZER_STAFF` 固定角色。
3. 对 `ORGANIZER_STAFF` 再确认当前活动授权且 `authorization_scope_code=APPLICATION_REVIEW_ASSIST`；管理员也须属于本组织，不因角色名自动跨组织。
4. 在同一事务内锁定当前责任记录，结束前任当前记录，插入新责任记录，写入原因和必要审计。
5. 事务提交后分别通知新旧责任人；通知失败不回滚责任变更。

责任变更不覆盖前任期间的操作、审计或业务结论；后续活动级最终动作每次实时复核当前指定责任人。

## A.5 多租户数据范围控制

### A.5.1 范围键策略

- 本候选不新增 `tenant` 表或 `tenant_id` 列。正式逻辑模型把主办组织作为租户隔离边界，Slice 0 现在创建最小的 `organizer`、`food_market` 范围锚点表，保存 `organizer_id`/`market_id` 的正式 MySQL 事实来源。
- 这两个锚点表只承载外部引用、名称、组织归属、创建/版本元数据和外键关系，不实现组织认证、市集创建、开放申请或生命周期状态；后续 Slice 直接扩展同名表，不重复建表。
- Slice 0 不提供锚点生命周期 HTTP API。部署前由受控初始化/管理数据流程写入生产锚点；所有生产 Controller/Service/Mapper 通过 `organizerRef`/`marketRef` 查询 MySQL，测试夹具只能初始化同一 MySQL 表，不能充当生产事实源。
- `organizer_member` 通过外键指向 `organizer`；`market_authorization`、`activity_reviewer_assignment` 通过 `(market_id, organizer_id)` 复合外键指向 `food_market`，从物理层闭合活动归属；通知、待办和审计的组织/活动列为空表示平台级，否则指向对应锚点。
- 平台级审计/通知可使 `organizer_id`、`market_id` 为空；组织/活动范围通知、待办、审计不得缺少适用范围键，且活动范围必须同时具备两个范围键。

### A.5.2 查询和写入门禁

| 访问类型 | 服务端强制条件 |
|---|---|
| 组织成员列表/写入 | 当前角色为本组织 `ORGANIZER_ADMIN`；SQL 先按 `organizer_id` 过滤 |
| 活动授权列表/写入 | 当前组织管理员 + 目标活动属于当前组织 + 成员属于当前组织 |
| 活动责任指定 | 当前组织管理员 + 活动属于当前组织 + 被指定成员/账户有效 + 当前活动授权有效 |
| 我的通知/待办 | `recipient_account_id`/`assignee_account_id` 等于当前账户，并叠加有效组织/活动关系 |
| 审计 | 审计可见范围不高于原业务事实；平台治理、组织、活动和本人范围分别裁决 |
| 统计/分页/count | 先执行范围过滤，再统计；不得从全表 count 推导其他租户存在性 |

### A.5.3 对象存在性和错误最小披露

对有私有范围的 `memberRef`、`authorizationRef`、`assignmentRef`、`todoRef` 和审计目标，服务端使用“目标引用 + 当前范围条件”一次查询；无结果统一为 `404 FORBIDDEN_OR_NOT_FOUND` 候选响应，不说明“对象不存在”还是“对象属于 B 租户”。

对不带目标引用的能力拒绝，例如工作人员尝试授予成员关系，返回 `403 FORBIDDEN` 候选响应，但不返回组织/账户详情。错误响应不包含 SQL、表名、内部主键、跨租户名称、计数、文件地址、Token 或异常栈。

## A.6 Transaction、一致性与错误处理

### A.6.1 事务边界

| 用例 | 同一事务内 | 事务后 |
|---|---|---|
| 建立/撤回组织成员 | 范围复核、当前关系锁定、成员当前视图、必要审计；只有该动作产生已批准责任任务时才同步写入关键 `todo_item` | 相关人员通知 |
| 授予/撤回活动授权 | 组织/成员/活动一致性、授权当前视图、必要审计；需要责任人处理的授权事件同步写入关键 `todo_item` | 责任人/被授权人通知 |
| 指定/变更活动责任 | 当前责任唯一性、前任结束、新任生效、必要审计、给新责任人的关键 `todo_item` | 新旧责任人通知 |
| 待办处理标记 | 接收人范围、待办版本、标记和审计 | 无需业务外部动作 |
| 当前上下文读取 | 只读查询；不强制写“上下文状态” | 可选最小访问审计，不影响业务事实 |

业务事实、`RequiredAuditService` 和责任事件所需的关键 `todo_item` 在同一事务内；任一必需待办或审计写入失败，整个业务事务回滚并返回 `503 REQUIRED_TODO_UNAVAILABLE`/受控系统错误，不允许出现“业务已成功但关键待办不存在”。通知不是关键待办的存储替身：它在提交后由独立事务尝试创建/投递，失败只形成通知失败事实或运行告警，不向原事务抛出回滚异常。提交后事件只携带已提交事实和 `todoRef`，不再负责补建关键待办。

### A.6.2 HTTP 错误候选矩阵

| HTTP | 错误码候选 | 使用边界 |
|---:|---|---|
| 400 | `VALIDATION_FAILED`、`INVALID_QUERY` | 请求结构、字段格式、分页或动作输入不满足协议校验 |
| 401 | `UNAUTHENTICATED` | 缺失、无效、过期、撤销或不可可信验证的 Access Token |
| 403 | `FORBIDDEN`、`SCOPE_DENIED` | 已认证但无该能力，且不涉及需要隐藏的私有目标 |
| 404 | `FORBIDDEN_OR_NOT_FOUND`、`NOT_FOUND_OR_NOT_PUBLIC` | 目标不存在、跨租户或当前主体不可见；响应必须等价 |
| 409 | `CONCURRENCY_CONFLICT`、`IDEMPOTENCY_KEY_CONFLICT`、`CONFLICT` | 版本过期、当前责任冲突、重复关系或同键异语义 |
| 422 | `REVIEWER_NOT_AUTHORIZED`、`ACTIVITY_NOT_ELIGIBLE` | 结构合法但业务前置或责任条件不满足；隐藏对象、跨租户或当前主体不可见的私有目标不得使用 422，仍按中性 404 处理 |
| 500/503 | `INTERNAL_ERROR`、`DEPENDENCY_UNAVAILABLE`、`REQUIRED_TODO_UNAVAILABLE` | 系统/数据库/安全依赖失败；关键待办无法与业务事实同事务落库时拒绝并回滚；不返回内部原因 |

表中的字符串错误标识继续作为迁移映射、日志和审计语义保留，不直接作为新响应体 `code`。新候选错误响应统一为 `Result<Void>`，JSON 字段严格为整数 `code`、中性 `msg`、`data: null`；`code` 采用六位 `HHHSSS`，前三位必须等于实际 HTTP 错误状态，后三位为该状态类别内永久稳定且不得复用的语义序号。每个既有字符串错误标识必须逐项映射到一个稳定整数码，禁止临时散落数字。成功与失败都必须在响应头返回 `X-Request-Id`，响应体不得包含 `requestId`、`message`、`fieldErrors`、`details` 或内部引用。所有失败 `Result` 的 `data` 均为 `null`；并发冲突不得通过错误 body 返回当前对象、版本或详情。授权调用方如需最新当前状态或版本，必须通过已有受授权查询接口重新读取；不新增响应头、字段、endpoint 或业务合同，`409 CONCURRENCY_CONFLICT` 语义保持不变。

## A.7 审计方案

### A.7.1 Slice 0 最小事件目录

| 事件代码候选 | 来源 | 记录内容 |
|---|---|---|
| `AUTH_LOGIN_SUCCESS` / `AUTH_LOGIN_FAILURE` / `AUTH_LOGOUT` | HUMAN | 账户、结果、时间、requestId；不记录密码和 Token 原文 |
| `IAM_CONTEXT_READ` / `CONTEXT_UNAVAILABLE` | HUMAN/SYSTEM | 当前角色/范围摘要类别、结果；不展开其他租户 |
| `ORGANIZER_MEMBER_GRANTED` / `ORGANIZER_MEMBER_REVOKED` | HUMAN | 操作者、组织、目标成员、有效期、理由、版本 |
| `MARKET_AUTHORIZATION_GRANTED` / `MARKET_AUTHORIZATION_REVOKED` | HUMAN | 操作者、组织、活动、成员、事项范围、理由、版本 |
| `ACTIVITY_REVIEWER_ASSIGNED` / `ACTIVITY_REVIEWER_CHANGED` | HUMAN | 前后责任引用、活动、组织、指定原因和生效点 |
| `ACCESS_DENIED_ROLE` / `ACCESS_DENIED_SCOPE` | HUMAN/SYSTEM | 目标类别、范围类别、结果类别；不泄露 B 对象详情 |
| `TODO_ACKNOWLEDGED` | HUMAN | 待办、操作者、结果和版本 |
| `TODO_CREATED` | SYSTEM | `todoRef`、来源事件、接收账户、组织/活动范围、结果；与产生责任的业务事实同事务 |
| `NOTICE_CREATED` / `NOTICE_DELIVERY_FAILED` | SYSTEM | 来源事件、接收范围、失败类别；不记录敏感正文；通知失败不影响 `TODO_CREATED` |
| `AUDIT_QUERY` | HUMAN | 查询主体、范围、时间窗和结果类别；不记录导出内容原文 |

Slice 0 不引入 AI 业务结论；`actor_kind_code` 保留 `HUMAN`/`SYSTEM`/`AI` 区分能力，但 AI 事件不在本 Slice 生成。

### A.7.2 审计不可替代规则

- `audit_log` 是关键授权、安全拒绝、责任和通知事件的正式追加记录；普通日志不替代它。
- 审计记录不更新、不删除、不把旧事实覆盖为新事实；更正表和资源级历史留到拥有对应业务对象的 Slice。
- 审计可见性不高于原对象可见性；平台管理员也必须有具体治理职责，不能把审计视为无条件全局视图。
- 审计写入失败对关键业务默认失败关闭；通知投递失败不是关键业务事实写入失败。

### A.7.3 Slice 0 最小审计读取合同

Slice 0 只开放以下三个资源限定 `GET` 历史路径，不提供 `/audit/all`、任意目标类型筛选或全租户导出：

1. `GET /organizers/{organizerRef}/members/{memberRef}/history`：读取该成员授权/撤回历史；当前组织 `ORGANIZER_ADMIN` 可读本组织，`ORGANIZER_STAFF` 不因工作人员身份自动获得成员治理历史。
2. `GET /markets/{marketRef}/authorizations/{authorizationRef}/history`：读取该活动授权/撤回历史；本组织管理员可读，当前拥有该活动相应协助范围的工作人员只读其授权范围内资源。
3. `GET /markets/{marketRef}/reviewer-assignments/{assignmentRef}/history`：读取该活动责任指定/变更历史；本组织管理员和该活动当前有效授权范围内的工作人员可读。

平台管理员只能在其已裁决的平台治理范围内读取上述具体资源；平台认证审核员、食品商户和游客没有 Slice 0 私有授权历史读取权。以上均不新增角色。查询必须先按路径资源和 `organizer_id`/`market_id` 定位，再按 `pageNum`、`pageSize`、可选 `from`/`to`/`action` 过滤；`pageNum` 默认 1，`pageSize` 默认 10、最大 100。结果使用资源专属业务列表 VO，包含 `records`、`total`、`pageNum`、`pageSize`、`pages`，其中记录只返回 `auditRef`、动作、结果、最小角色快照、受控原因、时间和必要版本；不得向 API 暴露 PageHelper、MyBatis-Plus 或其他框架分页对象。路径资源不存在、跨租户或当前主体无原始范围时使用等价的中性 404，响应体整数错误码前三位为 `404`，不得从状态、错误消息、数量或响应字段推断对象存在性。

## A.8 NOTICE 方案与“失败不回滚业务结果”

### A.8.1 Slice 0 只做系统内通知和待办

- `TodoService` 在产生责任的业务事务内创建关键 `todo_item`；`/me/todos` 直接查询该正式事实源。关键待办的来源事件、责任账户、组织/活动范围和唯一键与业务事实同事务提交。
- Slice 0 的关键待办最小目录是“活动审核责任指定/变更后需要当前责任人处理”的责任任务；凡后续经正式事件目录标记为 `actionable responsibility` 的活动授权事件，也必须走同一事务内 `todo_item` 路径；仅产生告知、不要求责任处理的成员授权/撤回不伪造关键待办。该分类由受控事件代码决定，不由客户端请求参数决定。
- 业务用例提交后才发布最小 `PostCommitSupportEvent`，事件携带已提交的 `todoRef`；`NoticeService` 只在提交后创建/投递系统内 `notification`，不得把通知当作关键待办补偿来源。
- 不在本 Slice 冻结短信、邮件、外呼、WebSocket、MQ、多渠道补达、完整重试和通知偏好。
- 到期只生成提醒/待办，不自动通过、拒绝、关闭、归档或改变任何正式业务状态。
- 责任被撤回或变更后，新的通知/待办按新范围生成；旧通知保留记录但每次点击/查询重新做授权，失权即不可访问详情。

### A.8.2 失败处理

1. 原业务事务完成必要业务事实、关键 `todo_item` 和审计后提交；任一必需待办写入失败则整体回滚并返回 `REQUIRED_TODO_UNAVAILABLE`，不产生成功响应。
2. 提交后独立调用通知支持；写入/投递 `notification` 失败时捕获异常，形成 `NOTICE_DELIVERY_FAILED` 的独立失败事实（数据库可用时写入通知状态/审计，否则只保留最小运行告警，不能伪称通知已送达）。
3. 通知失败不回滚原业务事实、关键待办或事务内审计；责任人仍可从 `/me/todos` 查询入口发现需处理事项。
4. Slice 0 不承诺跨进程崩溃后的可靠通知投递、无限重试或多渠道补达；本轮不引入 Outbox/MQ，也不把该项列为当前实现的可靠性前提。

## A.9 并发、幂等和当前唯一性

- 组织成员、活动授权、活动责任、待办均有 `version BIGINT`；更新/撤回/处理须带候选 `expectedVersion`，版本不符返回 `409 CONCURRENCY_CONFLICT`。
- 责任指定在同一事务锁定当前记录，结束旧记录后插入新记录；数据库当前唯一约束和服务重试共同保证一个活动最多一条当前责任。
- 同一成员/活动/事项范围的当前授权不允许并存；历史重新授权产生新事实，不覆盖旧记录。
- 所有允许安全重试的业务写操作（成员建立/撤回、活动授权建立/撤回、责任指定/变更）强制要求 `Idempotency-Key` Header，最大 128 个字符；Logout 是同一会话族撤销的幂等控制动作，也要求该 Header。登录和 Refresh 按认证 Token 协议处理，不用该 Header 伪造 Token 轮换幂等。
- 服务端对 Header 做 SHA-256 哈希，只在 MySQL 保留 7 天的可重放元数据（调用者/范围、请求指纹、原结果引用和创建时间），不存原始 key；审计行本身按审计保留策略保留，但超过 7 天不再作为幂等回放事实。Redis 不得作为幂等事实源。
- 同键同语义在 7 天窗口内返回原结果，响应 Header `Idempotency-Replayed: true`；首次处理返回 `Idempotency-Replayed: false`。该 Header 不改变业务响应 body；同键异语义返回 `409 IDEMPOTENCY_KEY_CONFLICT`。
- 幂等不替代数据库唯一约束、范围校验、当前责任复核或业务前置条件。

幂等元数据的 7 天窗口以 MySQL `created_at` 为准；窗口外相同 Header 视为新请求，但业务唯一约束和审计事实仍独立生效。

## A.10 Slice 0 明确不实现的内容

| 不实现项 | 原因 |
|---|---|
| 组织认证、市集创建/开放申请/生命周期 | 属于 Slice 1；本轮只建立最小 `organizer`/`food_market` 范围锚点并保存/校验活动范围键 |
| 商户、认证、材料、文件、现场、归档、公开投影 | 属于后续 Slice；不提前建表或 API |
| 五类角色以外的角色、账号切换和完整身份治理 | Slice 0 只实现五个既有角色的登录、固定上下文、刷新和退出；账号内切换与其他治理能力不在本轮 |
| 通用审计查询/万能更正接口 | 正式 API 只给出资源限定历史/更正；Slice 0 还没有可更正的后续业务对象 |
| 外部通知、多渠道补达、Outbox、MQ | NOTICE-04/05 为冲刺或后置；当前只保证关键待办 MySQL 可查，通知提交后独立处理 |
| 账号内多角色/多组织切换 | IAM-02 明确为条件性冲刺；MVP 使用不同账号完成不同角色 |

---

# B. 物理数据库设计

## B.1 物理设计总则

- 迁移工具：Flyway；候选增量名为 `V2__create_slice0_scope_notice_audit.sql`，不修改现有 V1 文件。
- 引擎：`InnoDB`；内部主键：`BIGINT NOT NULL AUTO_INCREMENT`；时间：`DATETIME(6)`，由服务端按统一 UTC 约定写入，不使用未确认的数据库自动更新时间。
- 业务/外部引用：`VARCHAR(64)`，机器代码和引用使用 `CHARACTER SET ascii COLLATE ascii_bin`；所有 API 外部引用必须符合 `<type-prefix>_<32位小写十六进制随机值>`，由 Java `SecureRandom` 生成 16 bytes；人类标题/说明使用 `utf8mb4`。
- 布尔当前标记：沿用 V1 的 `BOOLEAN NOT NULL DEFAULT TRUE/FALSE`；当前唯一标记统一使用 `TINYINT GENERATED ALWAYS AS (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED`，并参与命名当前唯一约束。
- 时间、状态、范围和引用格式一致性使用命名 `CHECK (...) ENFORCED`；Flyway 必须在约束无法以 `ENFORCED` 创建时失败停止，不得静默降级为应用校验。
- 当前可变记录使用 `version BIGINT NOT NULL DEFAULT 0`；追加审计无 `updated_at`/乐观锁字段，禁止原地更新/删除。
- 本轮不创建 `tenant` 表或 `tenant_id` 列；创建 `organizer`、`food_market` 两个最小范围锚点表和 `auth_refresh_token` 会话撤销事实表。锚点不承接组织认证、市集生命周期，`organizer_id` 仍是正式逻辑租户边界键，不是角色。

## B.2 现有 V1 与 Slice 0 增量

### B.2.1 V1 保持不变的三表

| 现有表 | Slice 0 使用方式 |
|---|---|
| `user_account` | 认证主体和账户外部引用来源；保留账户状态、密码哈希和时间字段 |
| `business_role` | 只保留五个批准角色；不追加租户、活动审核员或审计角色 |
| `account_role` | 固定角色授予/撤销历史；不加入 `organizer_id`、`market_id`、`tenant_id` |

### B.2.2 V1 的前向增量候选

V1 若尚未在任何共享/正式环境执行，可在实现任务中合并检查；若已执行，必须以新的向前迁移完成，不得改写 V1。

| 增量 | 物理候选 | 目的与实施说明 |
|---|---|---|
| `user_account.account_ref` | 最终为 `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL`，唯一索引 `uq_user_account_account_ref`，命名检查 `ck_user_account_account_ref_format CHECK (account_ref REGEXP '^acct_[0-9a-f]{32}$') ENFORCED` | API 不暴露内部 `BIGINT`；新账户由 Java `SecureRandom` 生成 `acct_` 加 32 位小写十六进制。已有账户由 Flyway 使用 MySQL `RANDOM_BYTES(16)` 回填，再建立唯一/非空约束 |
| `account_role` 索引 | `KEY ix_account_role_account_effective (account_id, effective_at, revoked_at, role_id)` | 加速当前角色解析，不改变授予/撤销事实和五角色种子 |

回填采用扩展—回填—收缩顺序：先以可空列加入 `account_ref`，使用 `CONCAT('acct_', LOWER(HEX(RANDOM_BYTES(16))))` 为每个空值生成 16 bytes 随机值，完成唯一性/格式检查后建立唯一索引、命名 `CHECK ... ENFORCED`，最后收缩为 `NOT NULL`。任何碰撞、重复或格式失败都使 Flyway 停止；不得使用内部 ID、登录标识、手机号或其他可推导值。

## B.3 Slice 0 新增表清单

| 表 | 逻辑所有者 | Slice 0 用途 | 父表外键状态 |
|---|---|---|---|
| `organizer` | 租户范围锚点 | 组织外部引用和最小范围事实；不实现组织认证/生命周期 | `created_by_account_id` 可空指向 V1 |
| `food_market` | 租户范围锚点 | 活动外部引用及其组织归属；不实现市集生命周期 | `organizer_id` 指向 `organizer`；`created_by_account_id` 可空指向 V1 |
| `auth_refresh_token` | IAM | Refresh Token 哈希、Token 家族轮换和 Access `sid` 撤销事实 | `account_id` 指向 V1；不使用 Redis/Session |
| `organizer_member` | 身份、授权与租户边界 | 组织成员授权当前视图和撤回事实 | `organizer_id` 指向 `organizer`；账户、授权人、撤回人指向 V1 |
| `market_authorization` | 身份、授权与租户边界 | 成员在指定活动的受控授权 | `(market_id, organizer_id)` 指向 `food_market`；成员和操作者指向 V1/成员表 |
| `activity_reviewer_assignment` | 主办组织与市集 | 逐场当前活动审核责任及变更历史 | `(market_id, organizer_id)` 指向 `food_market`；成员和操作者指向 V1/成员表 |
| `notification` | 横切支撑 | 系统内通知及通知失败/读取事实 | 接收人指向 V1；业务目标使用类型化外部引用 |
| `todo_item` | 横切支撑 | 责任待办、到期、处理标记 | 责任人/完成者指向 V1；业务目标使用类型化外部引用 |
| `audit_log` | 横切支撑 | 追加审计、拒绝、授权和提交后支持事实 | 人工账户可空以支持 SYSTEM/AI；业务目标采用多态外部引用 |

### B.3.1 表一：`organizer` 范围锚点

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `organizer_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部租户范围键，不对外返回 |
| `organizer_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE uq_organizer_ref` | API 组织外部引用；生成格式沿用外部引用候选 |
| `display_name` | `VARCHAR(200) CHARACTER SET utf8mb4` | `NOT NULL` | — | 最小显示名称；不承载认证/资质状态 |
| `created_by_account_id` | `BIGINT` | `NULL DEFAULT NULL` | `FK -> user_account(account_id)` | 受控初始化/管理数据的来源账户；系统初始化可空 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 锚点元数据乐观锁；Slice 0 不提供生命周期修改 API |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 元数据更新时间 |

只建立 `PK`、外部引用唯一约束和 `ix_organizer_created_by`；增加 `ck_organizer_ref_format CHECK (organizer_ref REGEXP '^org_[0-9a-f]{32}$') ENFORCED`、`ck_organizer_version CHECK (version >= 0) ENFORCED` 和 `ck_organizer_time_order CHECK (created_at <= updated_at) ENFORCED`；不增加认证、开放、申请、审核或归档状态列。生产代码通过 `organizer_ref` 解析 `organizer_id`，不通过测试数据或内部 ID 猜测。

### B.3.2 表二：`food_market` 范围锚点

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `market_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部活动范围键，不对外返回 |
| `market_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE uq_food_market_ref` | API 活动外部引用 |
| `organizer_id` | `BIGINT` | `NOT NULL` | `FK -> organizer(organizer_id)`；索引 `ix_market_organizer` | 租户归属，禁止空值 |
| `display_name` | `VARCHAR(200) CHARACTER SET utf8mb4` | `NOT NULL` | — | 最小显示名称；不承载市集生命周期 |
| `created_by_account_id` | `BIGINT` | `NULL DEFAULT NULL` | `FK -> user_account(account_id)` | 受控初始化/管理数据的来源账户；系统初始化可空 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 锚点元数据乐观锁；Slice 0 不提供生命周期修改 API |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 元数据更新时间 |

增加 `UNIQUE uq_food_market_id_organizer (market_id, organizer_id)`，供 `market_authorization`、`activity_reviewer_assignment` 以及活动范围支撑记录使用复合外键；增加 `ck_food_market_ref_format CHECK (market_ref REGEXP '^mkt_[0-9a-f]{32}$') ENFORCED`、`ck_food_market_version CHECK (version >= 0) ENFORCED` 和 `ck_food_market_time_order CHECK (created_at <= updated_at) ENFORCED`。Slice 0 只读该锚点和校验归属，不实现创建、开放、关闭或认证。

### B.3.3 表三：`auth_refresh_token`

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `auth_refresh_token_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `token_jti` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE uq_auth_refresh_jti` | Refresh JWT 的 `jti` |
| `token_family_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 索引 `ix_auth_refresh_family` | Access JWT 的 `sid`；同一家族共享 |
| `token_hash` | `CHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE uq_auth_refresh_hash` | Refresh JWT 原文的 SHA-256 十六进制哈希，不存原文 |
| `account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)`；索引 `ix_auth_refresh_account` | Token 所属账户 |
| `issued_at` | `DATETIME(6)` | `NOT NULL` | — | 签发时间 |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | — | Refresh 过期时间 |
| `revoked_at` | `DATETIME(6)` | `NULL DEFAULT NULL` | 索引的一部分 | 撤销/轮换时间；空表示该记录尚未撤销 |
| `replaced_by_token_jti` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL DEFAULT NULL` | — | 轮换后的新 `jti`；不允许客户端读取 |
| `revoke_reason_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL DEFAULT NULL` | — | `LOGOUT`、`ROTATED`、`REUSE_DETECTED` 等受控原因 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 轮换/撤销并发控制 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 撤销/轮换更新时间 |

索引为 `ix_auth_refresh_family (token_family_ref, revoked_at, expires_at)`、`ix_auth_refresh_account (account_id, issued_at)`；增加 `ck_auth_refresh_jti_format CHECK (token_jti REGEXP '^jti_[0-9a-f]{32}$') ENFORCED`、`ck_auth_refresh_family_format CHECK (token_family_ref REGEXP '^fam_[0-9a-f]{32}$') ENFORCED`、`ck_auth_refresh_time_order CHECK (issued_at < expires_at) ENFORCED`、`ck_auth_refresh_revoke_order CHECK (revoked_at IS NULL OR revoked_at >= issued_at) ENFORCED` 和 `ck_auth_refresh_version CHECK (version >= 0) ENFORCED`。`expires_at` 即该 Token family 的绝对过期点：登录时为签发时间后 7 天，轮换时原值继承，不得向后延长。Access 校验 `sid` 时要求该家族存在至少一条未撤销且未过期记录；Refresh 轮换锁定当前 `jti`/哈希记录，重放则撤销整个家族。该表不是 Spring Session，不使用 Redis。

## B.4 表四：`organizer_member`

### B.4.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `organizer_member_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键，不对外返回 |
| `member_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部引用；固定为 `mem_` 加 32 位小写十六进制随机值 |
| `organizer_id` | `BIGINT` | `NOT NULL` | `FK -> organizer(organizer_id)`；索引 `ix_member_organizer_account` | 组织/租户边界键 |
| `account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 成员账户 |
| `effective_at` | `DATETIME(6)` | `NOT NULL` | — | 授权生效时间 |
| `expires_at` | `DATETIME(6)` | `NULL` | — | 可选失效时间；不得早于生效时间 |
| `revoked_at` | `DATETIME(6)` | `NULL` | — | 撤回事实；撤回不删除记录 |
| `is_current` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 当前视图标记 | 当前有效关系候选 |
| `current_unique_marker` | `TINYINT GENERATED ALWAYS AS (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED` | 生成列 | 当前唯一键组成列 | `is_current=TRUE` 时为 `1`，否则为 `NULL`；用于实现每个组织/账户最多一条当前成员资格 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 乐观锁 |
| `granted_by_account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 授权人 |
| `revoked_by_account_id` | `BIGINT` | `NULL` | `FK -> user_account(account_id)` | 撤回人 |
| `revocation_reason` | `VARCHAR(500)` | `NULL` | — | 撤回说明；敏感内容禁止写入 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 当前视图最后更新时间 |

候选唯一约束：`uq_member_current (organizer_id, account_id, current_unique_marker)`、`uq_member_identity (organizer_member_id, organizer_id)`；候选普通索引：`ix_member_organizer_account (organizer_id, account_id, is_current, effective_at)`、`ix_member_account (account_id, is_current, effective_at)`。增加 `ck_member_ref_format CHECK (member_ref REGEXP '^mem_[0-9a-f]{32}$') ENFORCED`、`ck_member_time_order CHECK (expires_at IS NULL OR expires_at > effective_at) ENFORCED`、`ck_member_revoke_order CHECK (revoked_at IS NULL OR revoked_at >= effective_at) ENFORCED`、`ck_member_current_state CHECK (is_current = FALSE OR revoked_at IS NULL) ENFORCED` 和 `ck_member_version CHECK (version >= 0) ENFORCED`。`uq_member_identity` 供活动授权/责任表以 `(organizer_member_id, organizer_id)` 复合外键校验成员组织归属。

### B.4.2 历史策略

撤回将当前记录置为非当前并填充撤回事实，重新授权新建记录；旧记录和 `audit_log` 均保留。若正式决定需要更细的授权变更历史，再由后续前向迁移增加专用历史表，不在本 Slice 擅自增加。

## B.5 表五：`market_authorization`

### B.5.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `market_authorization_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `authorization_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部引用 |
| `organizer_id` | `BIGINT` | `NOT NULL` | `FK -> organizer(organizer_id)`；复合 FK 的一部分 | 租户边界 |
| `market_id` | `BIGINT` | `NOT NULL` | `FK -> food_market(market_id, organizer_id)`；索引 | 活动范围键；与组织归属物理一致 |
| `organizer_member_id` | `BIGINT` | `NOT NULL` | `FK (organizer_member_id, organizer_id) -> organizer_member(organizer_member_id, organizer_id)` | 被授权成员 |
| `authorization_scope_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `CHECK ... ENFORCED` | Slice 0 仅允许 `APPLICATION_REVIEW_ASSIST`、`ONSITE_OPERATION_ASSIST`；不是角色 |
| `effective_at` | `DATETIME(6)` | `NOT NULL` | — | 授权生效时间 |
| `expires_at` | `DATETIME(6)` | `NULL` | — | 可选失效时间 |
| `revoked_at` | `DATETIME(6)` | `NULL` | — | 撤回事实 |
| `is_current` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 当前视图标记 | 当前授权 |
| `current_unique_marker` | `TINYINT GENERATED ALWAYS AS (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED` | 生成列 | 当前唯一键组成列 | 防止同活动/成员/事项范围双当前 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 乐观锁 |
| `granted_by_account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 授权人 |
| `revoked_by_account_id` | `BIGINT` | `NULL` | `FK -> user_account(account_id)` | 撤回人 |
| `revocation_reason` | `VARCHAR(500)` | `NULL` | — | 撤回说明 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 当前视图更新时间 |

候选唯一约束：`uq_market_auth_current (market_id, organizer_member_id, authorization_scope_code, current_unique_marker)`；候选索引：`ix_market_auth_scope (organizer_id, market_id, is_current, effective_at)`、`ix_market_auth_member (organizer_member_id, is_current, effective_at)`。增加 `ck_market_auth_ref_format CHECK (authorization_ref REGEXP '^authz_[0-9a-f]{32}$') ENFORCED`、`ck_market_auth_scope_code CHECK (authorization_scope_code IN ('APPLICATION_REVIEW_ASSIST', 'ONSITE_OPERATION_ASSIST')) ENFORCED`、`ck_market_auth_time_order CHECK (expires_at IS NULL OR expires_at > effective_at) ENFORCED`、`ck_market_auth_revoke_order CHECK (revoked_at IS NULL OR revoked_at >= effective_at) ENFORCED`、`ck_market_auth_current_state CHECK (is_current = FALSE OR revoked_at IS NULL) ENFORCED` 和 `ck_market_auth_version CHECK (version >= 0) ENFORCED`。`(market_id, organizer_id)` 复合外键与 Service 的当前范围复核共同保证活动归属。

## B.6 表六：`activity_reviewer_assignment`

### B.6.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `assignment_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `assignment_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部引用 |
| `organizer_id` | `BIGINT` | `NOT NULL` | `FK -> organizer(organizer_id)`；复合 FK 的一部分 | 组织/租户范围 |
| `market_id` | `BIGINT` | `NOT NULL` | `FK -> food_market(market_id, organizer_id)`；索引 | 活动范围；与组织归属物理一致 |
| `organizer_member_id` | `BIGINT` | `NOT NULL` | `FK (organizer_member_id, organizer_id) -> organizer_member(organizer_member_id, organizer_id)` | 被指定的既有成员 |
| `assigned_at` | `DATETIME(6)` | `NOT NULL` | — | 生效点 |
| `ended_at` | `DATETIME(6)` | `NULL` | — | 前任责任结束点 |
| `is_current` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 当前视图标记 | 当前责任 |
| `current_unique_marker` | `TINYINT GENERATED ALWAYS AS (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED` | 生成列 | `UNIQUE (market_id, current_unique_marker)` | 一个活动最多一名当前责任人 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 乐观锁 |
| `assigned_by_account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 指定/变更操作者 |
| `change_reason` | `VARCHAR(500)` | `NOT NULL` | — | 指定/变更原因 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 当前视图更新时间 |

候选索引：`ix_reviewer_assignment_scope (organizer_id, market_id, is_current)`、`ix_reviewer_assignment_member (organizer_member_id, assigned_at)`；增加 `ck_assignment_ref_format CHECK (assignment_ref REGEXP '^asg_[0-9a-f]{32}$') ENFORCED`、`ck_assignment_time_order CHECK (ended_at IS NULL OR ended_at >= assigned_at) ENFORCED`、`ck_assignment_current_state CHECK (is_current = FALSE OR ended_at IS NULL) ENFORCED` 和 `ck_assignment_version CHECK (version >= 0) ENFORCED`。该表不存 `reviewer_role`，不新增 `ACTIVITY_REVIEWER`。

## B.7 表七：`notification`

### B.7.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `notification_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `notification_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部引用 |
| `recipient_account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 接收人 |
| `organizer_id` | `BIGINT` | `NULL` | `FK -> organizer(organizer_id)`；索引；复合 FK 的一部分 | 组织范围；平台通知可空 |
| `market_id` | `BIGINT` | `NULL` | `FK (market_id, organizer_id) -> food_market(market_id, organizer_id)`；索引 | 活动范围；非活动通知可空 |
| `source_event_key` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 与接收人/类型组成唯一 | 来源事件幂等键 |
| `notification_type_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 与来源事件组成唯一 | 受控通知类型 |
| `title` | `VARCHAR(200)` | `NOT NULL` | — | 最小标题，不含跨租户详情 |
| `summary` | `VARCHAR(500)` | `NULL` | — | 最小摘要 |
| `available_at` | `DATETIME(6)` | `NOT NULL` | — | 系统内可查时间 |
| `read_at` | `DATETIME(6)` | `NULL` | — | 本人读取事实 |
| `delivery_state_code` | `VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL DEFAULT 'AVAILABLE'` | 受控代码 | Slice 0 只表达系统内可查/失败事实 |
| `failure_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 支持安排失败类别，不存堆栈/秘密 |
| `created_by_account_id` | `BIGINT` | `NULL` | `FK -> user_account(account_id)` | HUMAN 可有；SYSTEM 可空 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 读取/失败状态更新时间 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 读取标记并发控制 |

候选唯一：`uq_notification_event (recipient_account_id, notification_type_code, source_event_key)`；候选索引：`ix_notification_recipient_read (recipient_account_id, read_at, available_at)`、`ix_notification_scope (organizer_id, market_id, available_at)`；增加 `ck_notification_ref_format CHECK (notification_ref REGEXP '^notif_[0-9a-f]{32}$') ENFORCED`、`ck_notification_scope_pair CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED`、`ck_notification_delivery_state CHECK (delivery_state_code IN ('AVAILABLE', 'DELIVERY_FAILED')) ENFORCED`、`ck_notification_failure_state CHECK ((delivery_state_code = 'AVAILABLE' AND failure_code IS NULL) OR (delivery_state_code = 'DELIVERY_FAILED' AND failure_code IS NOT NULL)) ENFORCED`、`ck_notification_read_time CHECK (read_at IS NULL OR read_at >= available_at) ENFORCED`、`ck_notification_time_order CHECK (created_at <= updated_at) ENFORCED` 和 `ck_notification_version CHECK (version >= 0) ENFORCED`。通知内容不存原件、Token、密码、跨租户名称或完整内部链接。

## B.8 表八：`todo_item`

### B.8.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `todo_item_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `todo_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部引用 |
| `assignee_account_id` | `BIGINT` | `NOT NULL` | `FK -> user_account(account_id)` | 当前责任人 |
| `organizer_id` | `BIGINT` | `NULL` | `FK -> organizer(organizer_id)`；索引；复合 FK 的一部分 | 组织范围 |
| `market_id` | `BIGINT` | `NULL` | `FK (market_id, organizer_id) -> food_market(market_id, organizer_id)`；索引 | 活动范围 |
| `source_event_key` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 与责任人/类型组成唯一 | 来源事件幂等键 |
| `todo_type_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 与来源事件组成唯一 | 受控待办类型 |
| `todo_state_code` | `VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL DEFAULT 'PENDING'` | 受控任务事实代码 | Slice 0 候选 `PENDING`/`COMPLETED`/`TRANSFERRED` |
| `title` | `VARCHAR(200)` | `NOT NULL` | — | 最小待办标题 |
| `summary` | `VARCHAR(500)` | `NULL` | — | 最小待办摘要 |
| `due_at` | `DATETIME(6)` | `NULL` | — | 可选期限 |
| `acknowledged_at` | `DATETIME(6)` | `NULL` | — | 处理标记，不等于业务结论 |
| `completed_at` | `DATETIME(6)` | `NULL` | — | 只能由对应业务动作或明确人工结果触发 |
| `completed_by_account_id` | `BIGINT` | `NULL` | `FK -> user_account(account_id)` | 完成者 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | — | 当前任务更新时间 |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | — | 处理标记并发控制 |

候选唯一：`uq_todo_event (assignee_account_id, todo_type_code, source_event_key)`；候选索引：`ix_todo_assignee_state_due (assignee_account_id, todo_state_code, due_at)`、`ix_todo_scope_state (organizer_id, market_id, todo_state_code)`；增加 `ck_todo_ref_format CHECK (todo_ref REGEXP '^todo_[0-9a-f]{32}$') ENFORCED`、`ck_todo_scope_pair CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED`、`ck_todo_state CHECK (todo_state_code IN ('PENDING', 'COMPLETED', 'TRANSFERRED')) ENFORCED`、`ck_todo_completion_state CHECK ((todo_state_code = 'COMPLETED' AND completed_at IS NOT NULL) OR (todo_state_code <> 'COMPLETED' AND completed_at IS NULL)) ENFORCED`、`ck_todo_completion_time CHECK (completed_at IS NULL OR completed_at >= created_at) ENFORCED`、`ck_todo_time_order CHECK (created_at <= updated_at) ENFORCED` 和 `ck_todo_version CHECK (version >= 0) ENFORCED`。凡属于责任事件目录的关键待办，必须在产生责任/授权业务事实的同一事务插入本表；`/me/todos` 以本表为正式可发现来源，不能由提交后通知补建。

## B.9 表九：`audit_log`

### B.9.1 字段、约束和索引

| 列 | MySQL 类型 | NULL / DEFAULT | PK / FK / UNIQUE | 说明 |
|---|---|---|---|---|
| `audit_log_id` | `BIGINT` | `NOT NULL` | `PK`、`AUTO_INCREMENT` | 内部主键 |
| `audit_ref` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 外部审计引用 |
| `event_key` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | `UNIQUE` | 审计事件幂等标识 |
| `actor_kind_code` | `VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | 受控 `HUMAN`/`SYSTEM`/`AI` | 来源区分 |
| `actor_account_id` | `BIGINT` | `NULL` | `FK -> user_account(account_id)` | SYSTEM/AI 可空 |
| `actor_role_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 操作当时的角色快照，不作为授权事实 |
| `organizer_id` | `BIGINT` | `NULL` | `FK -> organizer(organizer_id)`；范围索引；复合 FK 的一部分 | 组织范围 |
| `market_id` | `BIGINT` | `NULL` | `FK (market_id, organizer_id) -> food_market(market_id, organizer_id)`；范围索引 | 活动范围 |
| `action_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | — | 动作代码 |
| `target_type_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | — | 目标类型 |
| `target_ref` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 外部目标引用；无目标安全事件可空 |
| `result_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NOT NULL` | — | 成功/拒绝/失败类别 |
| `reason_code` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 受控原因代码 |
| `reason_summary` | `VARCHAR(500)` | `NULL` | — | 最小说明，禁止秘密/原件 |
| `request_id` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 请求关联标识 |
| `idempotency_scope` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | 与 key hash 联合唯一 | 幂等作用域 |
| `idempotency_key_hash` | `CHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | 与作用域联合唯一 | 只存哈希，不存原始 key |
| `request_fingerprint` | `CHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 请求语义指纹 |
| `result_resource_type` | `VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 幂等回放用最小类型 |
| `result_resource_ref` | `VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin` | `NULL` | — | 幂等回放用外部引用 |
| `occurred_at` | `DATETIME(6)` | `NOT NULL` | — | 业务事件发生时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | — | 审计落库时间 |

候选索引：`ix_audit_target_time (target_type_code, target_ref, occurred_at)`、`ix_audit_scope_time (organizer_id, market_id, occurred_at)`、`ix_audit_actor_time (actor_account_id, occurred_at)`、`ix_audit_result_time (result_code, occurred_at)`；候选联合唯一：`uq_audit_idempotency (idempotency_scope, idempotency_key_hash)`；增加 `ck_audit_ref_format CHECK (audit_ref REGEXP '^aud_[0-9a-f]{32}$') ENFORCED`、`ck_audit_scope_pair CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED`、`ck_audit_event_time CHECK (occurred_at <= created_at) ENFORCED` 和 `ck_audit_idempotency_pair CHECK ((idempotency_scope IS NULL AND idempotency_key_hash IS NULL) OR (idempotency_scope IS NOT NULL AND idempotency_key_hash IS NOT NULL)) ENFORCED`。幂等回放只使用 `created_at >= CURRENT_TIMESTAMP(6) - INTERVAL 7 DAY` 的 MySQL 记录；审计记录本身不因幂等窗口到期删除。

`audit_log` 无 `updated_at`、`version` 和业务删除路径。`reason_summary` 只保存最小说明，不保存密码、Token、密钥、完整材料、AI 提示全文、SQL、堆栈和跨租户明细。

## B.10 Flyway 增量顺序和失败处理

候选迁移顺序（仍为一个向前 `V2__create_slice0_scope_notice_audit.sql`，实现时按下列依赖顺序建表）：

1. 校验 V1 已成功，确认五个角色代码未被改写；
2. 以可空方式扩展 `user_account.account_ref`；使用 MySQL `CONCAT('acct_', LOWER(HEX(RANDOM_BYTES(16))))` 为已有账户安全随机回填，循环处理碰撞并校验 `^acct_[0-9a-f]{32}$`；随后创建 `uq_user_account_account_ref`、`ck_user_account_account_ref_format ... ENFORCED` 并收缩为 `NOT NULL`；
3. 增加 `account_role` 当前解析索引；
4. 创建 `organizer` 范围锚点及外部引用唯一约束；
5. 创建 `food_market` 范围锚点及 `organizer` 外键、活动/组织复合唯一约束；
6. 创建 `auth_refresh_token` 及账户外键、Token 家族/哈希唯一约束；
7. 创建 `organizer_member` 及组织/账户/操作者外键；
8. 创建 `market_authorization` 及成员、组织和活动/组织复合外键；
9. 创建 `activity_reviewer_assignment` 及成员、组织和活动/组织复合外键；
10. 创建 `notification`、`todo_item`、`audit_log`，按可空规则建立组织/活动范围外键；
11. 执行表结构、索引、唯一约束、`TINYINT GENERATED ALWAYS AS (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED`、复合外键和全部命名 `CHECK ... ENFORCED` 验证，再开放应用写入；任一约束不能以 `ENFORCED` 建立时迁移失败停止。

迁移采用 Flyway 前向策略：迁移失败停止启动并保留原数据库事实；不修改已执行 V1，不编写自动 Down Migration，不用 `clean` 回退。`organizer`/`food_market` 在本 V2 中先建成范围锚点，Slice 1 通过新的向前迁移扩展其业务字段/状态；不得另建同义父表，也不得在没有脏数据检查时改变外键。

## B.11 不纳入 Slice 0 的表

`tenant`、`organizer_certification`、商户/认证/材料/文件/申请/现场/归档/公开相关表、`correction_record`、Outbox/消息表、限流表和分布式锁表均不在本轮物理化范围内。`organizer`、`food_market` 仅以范围锚点最小形态存在；`auth_refresh_token` 是本 Slice 已闭合的 JWT Refresh 轮换/撤销事实，不是 Spring Session。

---

# C. OpenAPI 3.1 合同

## C.0 2026-08-19 正式批准/冻结：统一响应、请求标识与分页替换合同

本节已于 2026-08-19 经 Chat 最终独立复核 A 和项目负责人正式批准、生效并冻结，只同步公共技术合同，不重开 Slice 0 路径、角色、权限、状态、事务或业务语义设计。该正式状态不表示实际 OpenAPI 或代码已经同步。

### C.0.1 响应与错误

- 除文件下载、SSE、流式响应等明确不适合 JSON 包络的端点外，成功和失败 JSON 均使用 `Result<T>`；字段严格为 `code: Integer`、`msg: String`、`data: T`。
- `Result.success()` 和 `Result.success(data)` 的响应体 `code` 固定为 `200`，表示业务成功；实际 HTTP 状态仍按合同使用 200/201/202/204 等语义，不得把所有失败改成 HTTP 200。
- 失败由 `BusinessException`、`ErrorCode` 和 `GlobalExceptionHandler` 统一转换；错误 `code` 使用六位 `HHHSSS`，前三位等于实际 HTTP 错误状态，后三位为该状态类别内稳定且永久不得复用的语义序号。`ErrorCode` 至少包含 `Integer code`、`HttpStatus httpStatus`、`String defaultMsg`。
- 错误体严格为 `code`、`msg`、`data: null`。既有 `VALIDATION_FAILED`、`FORBIDDEN_OR_NOT_FOUND` 等字符串标识保留为迁移注册表/日志/审计语义，并在实施前逐项映射到稳定整数码。
- 成功、失败和不使用 JSON 包络的特殊响应都必须返回响应头 `X-Request-Id`。请求标识进入 MDC 和日志链路，响应体不得出现 `requestId`。

### C.0.2 分页与业务 VO

- 分页查询统一接收 `pageNum` 和 `pageSize`；默认值分别为 1 和 10，`pageSize` 最大 100。`page[after]`、`page[size]` 和游标分页退出当前正式合同，不提供新旧双合同。
- 实现可使用 PageHelper 完成数据库分页，但 Controller、DTO、VO 和 OpenAPI 不得暴露 PageHelper `PageInfo`、MyBatis-Plus `IPage/Page` 或其他框架类型。
- 每个分页端点返回资源专属 `XxxListVO`，且分页字段固定为 `records`、`total`、`pageNum`、`pageSize`、`pages`；不得建立或暴露通用 `PageDTO`、`PageVO`、`PageResult`、`CommonPage`、`Envelope` 等公共分页包络。
- 对同一条查询，禁止同时使用 PageHelper 与 MyBatis-Plus `PaginationInnerInterceptor`，避免重复分页和计数偏差。

### C.0.3 OpenAPI 后续同步门禁

- 下方 YAML 是 `OLD_FORMAL_BASELINE` 历史片段，其旧包络、正文 `requestId` 和游标参数不属于 2026-08-19 新正式合同。
- 本轮不修改 `backend/src/main/resources/openapi/**` 或其他实际 OpenAPI 文件，`OPENAPI_IMPLEMENTATION_CHANGED=NO`。
- 后续必须把全部受影响操作和组件同步为本节正式合同，重新校验路径/operationId/local ref/响应头/状态码/示例；完成前不得报告 OpenAPI 已同步或实现验收通过。

## C.1 OLD_FORMAL_BASELINE：公共骨架和计数（历史保留）

本候选建立项目级 OpenAPI 3.1 骨架，并把 Slice 0 所需认证和资源限定历史一起闭合；不扩展到后续业务能力：

- **16 条外部方法/路径操作候选，分布在 15 个路径模板**：认证 3 条；`/me/context` 1 条；成员 3 条；活动授权 2 条；责任指定 1 条；通知/待办 3 条；成员/活动授权/责任历史各 1 条。
- **8 个正式操作组来源/扩展**：IAM 认证、`API-IAM-001`—`004`、`API-ORG-005` 的责任指定子动作、`API-SUP-003`、`API-SUP-004` 的三个资源限定历史子动作。
- **2 个内部契约**：`RecordRequiredAudit(event)`、`SchedulePostCommitNotification(committedEvent, todoRef)`；它们不是外部 HTTP 路径，关键 `todo_item` 不由第二个契约补建。
- 不新增 `/audit/all`、通用 `targetType` 审计路径或后续组织/市集生命周期接口。

## C.2 OLD_FORMAL_BASELINE：OpenAPI 3.1 骨架片段（历史保留）

以下是 2026-08-14 已承接 Chat 正式决定的 Slice 0 历史公共骨架。它保留 `/api/v1`、外部引用格式、旧分页/包络和认证密码学参数的批准证据；其中与 C.0 冲突的旧分页、旧响应包络和正文 `requestId` 仅作历史留存，不得作为新候选获批后的实现依据。

```yaml
openapi: 3.1.0
info:
  title: 浙江食品市集平台 API
  version: 0.1.0-slice0-candidate
  description: Slice 0 候选；未批准前不得作为正式 API 文件发布。
servers:
  - url: /api/v1
    description: Slice 0 正式 API 前缀
tags:
  - name: IAM
  - name: ORG-STAFF
  - name: NOTICE
  - name: AUDIT
  - name: TENANT
security:
  - bearerAuth: []
paths:
  /auth/login:
    post:
      tags: [IAM]
      operationId: login
      security: []
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/LoginRequest'}
      responses:
        '200': {$ref: '#/components/responses/LoginSucceeded'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/AuthenticationFailed'}

  /auth/refresh:
    post:
      tags: [IAM]
      operationId: refreshAccessToken
      security: [{refreshCookie: []}]
      parameters:
        - {$ref: '#/components/parameters/CsrfToken'}
      responses:
        '200': {$ref: '#/components/responses/TokenRefreshed'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/RefreshRejected'}
        '403': {$ref: '#/components/responses/CsrfRejected'}

  /auth/logout:
    post:
      tags: [IAM, AUDIT]
      operationId: logout
      security: [{refreshCookie: []}]
      parameters:
        - {$ref: '#/components/parameters/CsrfToken'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      responses:
        '204':
          description: 会话已退出且 Refresh/CSRF Cookie 已清除
          headers:
            Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
        '401': {$ref: '#/components/responses/RefreshRejected'}
        '403': {$ref: '#/components/responses/CsrfRejected'}

  /me/context:
    get:
      tags: [IAM, TENANT]
      operationId: getCurrentContext
      security: [{bearerAuth: []}]
      responses:
        '200': {$ref: '#/components/responses/CurrentContext'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '409': {$ref: '#/components/responses/ContextUnavailable'}

  /organizers/{organizerRef}/members:
    get:
      tags: [ORG-STAFF, TENANT]
      operationId: listOrganizerMembers
      parameters:
        - {$ref: '#/components/parameters/OrganizerRef'}
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
      responses:
        '200': {$ref: '#/components/responses/MemberList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
    post:
      tags: [ORG-STAFF, TENANT]
      operationId: grantOrganizerMember
      parameters:
        - {$ref: '#/components/parameters/OrganizerRef'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/GrantMemberRequest'}
      responses:
        '201': {$ref: '#/components/responses/MemberCreated'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}
        '503': {$ref: '#/components/responses/RequiredTodoUnavailable'}

  /organizers/{organizerRef}/members/{memberRef}/revoke:
    post:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: revokeOrganizerMember
      parameters:
        - {$ref: '#/components/parameters/OrganizerRef'}
        - {$ref: '#/components/parameters/MemberRef'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/RevokeRequest'}
      responses:
        '200': {$ref: '#/components/responses/MemberView'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}
        '503': {$ref: '#/components/responses/RequiredTodoUnavailable'}

  /markets/{marketRef}/authorizations:
    post:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: grantMarketAuthorization
      parameters:
        - {$ref: '#/components/parameters/MarketRef'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/GrantAuthorizationRequest'}
      responses:
        '201': {$ref: '#/components/responses/AuthorizationCreated'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}
        '503': {$ref: '#/components/responses/RequiredTodoUnavailable'}

  /markets/{marketRef}/authorizations/{authorizationRef}/revoke:
    post:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: revokeMarketAuthorization
      parameters:
        - {$ref: '#/components/parameters/MarketRef'}
        - {$ref: '#/components/parameters/AuthorizationRef'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/RevokeRequest'}
      responses:
        '200': {$ref: '#/components/responses/AuthorizationView'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}
        '503': {$ref: '#/components/responses/RequiredTodoUnavailable'}

  /markets/{marketRef}/reviewer-assignments:
    post:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: assignActivityReviewer
      parameters:
        - {$ref: '#/components/parameters/MarketRef'}
        - {$ref: '#/components/parameters/IdempotencyKey'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/AssignReviewerRequest'}
      responses:
        '201': {$ref: '#/components/responses/ReviewerCreated'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}
        '422': {$ref: '#/components/responses/ReviewerNotAuthorized'}
        '503': {$ref: '#/components/responses/RequiredTodoUnavailable'}

  /organizers/{organizerRef}/members/{memberRef}/history:
    get:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: getOrganizerMemberHistory
      parameters:
        - {$ref: '#/components/parameters/OrganizerRef'}
        - {$ref: '#/components/parameters/MemberRef'}
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
        - {$ref: '#/components/parameters/HistoryFrom'}
        - {$ref: '#/components/parameters/HistoryTo'}
        - {$ref: '#/components/parameters/HistoryAction'}
      responses:
        '200': {$ref: '#/components/responses/HistoryList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}

  /markets/{marketRef}/authorizations/{authorizationRef}/history:
    get:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: getMarketAuthorizationHistory
      parameters:
        - {$ref: '#/components/parameters/MarketRef'}
        - {$ref: '#/components/parameters/AuthorizationRef'}
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
        - {$ref: '#/components/parameters/HistoryFrom'}
        - {$ref: '#/components/parameters/HistoryTo'}
        - {$ref: '#/components/parameters/HistoryAction'}
      responses:
        '200': {$ref: '#/components/responses/HistoryList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}

  /markets/{marketRef}/reviewer-assignments/{assignmentRef}/history:
    get:
      tags: [ORG-STAFF, TENANT, AUDIT]
      operationId: getReviewerAssignmentHistory
      parameters:
        - {$ref: '#/components/parameters/MarketRef'}
        - {$ref: '#/components/parameters/AssignmentRef'}
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
        - {$ref: '#/components/parameters/HistoryFrom'}
        - {$ref: '#/components/parameters/HistoryTo'}
        - {$ref: '#/components/parameters/HistoryAction'}
      responses:
        '200': {$ref: '#/components/responses/HistoryList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '403': {$ref: '#/components/responses/Forbidden'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}

  /me/notifications:
    get:
      tags: [NOTICE, TENANT]
      operationId: listMyNotifications
      parameters:
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
        - name: unread
          in: query
          schema: {type: boolean}
      responses:
        '200': {$ref: '#/components/responses/NotificationList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}

  /me/todos:
    get:
      tags: [NOTICE, TENANT]
      operationId: listMyTodos
      parameters:
        - {$ref: '#/components/parameters/PageAfter'}
        - {$ref: '#/components/parameters/PageSize'}
        - name: state
          in: query
          schema: {$ref: '#/components/schemas/TodoState'}
      responses:
        '200': {$ref: '#/components/responses/TodoList'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}

  /todos/{todoRef}/acknowledge:
    post:
      tags: [NOTICE, TENANT, AUDIT]
      operationId: acknowledgeTodo
      parameters:
        - {$ref: '#/components/parameters/TodoRef'}
      requestBody:
        required: true
        content:
          application/json:
            schema: {$ref: '#/components/schemas/ExpectedVersionRequest'}
      responses:
        '200': {$ref: '#/components/responses/TodoView'}
        '400': {$ref: '#/components/responses/ValidationFailed'}
        '401': {$ref: '#/components/responses/Unauthenticated'}
        '404': {$ref: '#/components/responses/ForbiddenOrNotFound'}
        '409': {$ref: '#/components/responses/Conflict'}

components:
  securitySchemes:
    bearerAuth:
      type: http
      scheme: bearer
      bearerFormat: JWT
      description: RS256 Access JWT；RSA 密钥至少 2048 bit，JWT Header 必须有 kid；Access TTL 为 15 分钟，每个受控请求按 sid 回源校验 MySQL 活跃会话和当前授权。
    refreshCookie:
      type: apiKey
      in: cookie
      name: refresh_token
      description: 生产 Cookie 固定 HttpOnly=true、Secure=true、SameSite=Strict、Path=/api/v1/auth 且不设置 Domain；仅 localhost HTTP local profile 可将 Secure=false；Refresh JWT 不得进入 JSON、URL、日志或前端持久化存储。
  parameters:
    OrganizerRef: {name: organizerRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    MarketRef: {name: marketRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    MemberRef: {name: memberRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    AuthorizationRef: {name: authorizationRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    AssignmentRef: {name: assignmentRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    TodoRef: {name: todoRef, in: path, required: true, schema: {$ref: '#/components/schemas/ExternalRef'}}
    PageAfter: {name: 'page[after]', in: query, required: false, schema: {type: string, maxLength: 256}}
    PageSize: {name: 'page[size]', in: query, required: false, schema: {type: integer, minimum: 1, maximum: 100, default: 20}}
    IdempotencyKey: {name: Idempotency-Key, in: header, required: true, description: 安全重试写操作必填；服务端计算 SHA-256 并在 MySQL 保留 7 天，不使用 Redis, schema: {type: string, minLength: 1, maxLength: 128}}
    CsrfToken: {name: X-CSRF-Token, in: header, required: true, schema: {type: string, minLength: 16, maxLength: 256}}
    HistoryFrom: {name: from, in: query, required: false, schema: {type: string, format: date-time}}
    HistoryTo: {name: to, in: query, required: false, schema: {type: string, format: date-time}}
    HistoryAction: {name: action, in: query, required: false, schema: {type: string, minLength: 1, maxLength: 64, pattern: '^[A-Z][A-Z0-9_]{0,63}$'}}
  headers:
    IdempotencyReplayed:
      description: 是否从 7 天 MySQL 幂等窗口回放；不修改业务响应 body
      schema: {type: string, enum: ['true', 'false']}
  schemas:
    ExternalRef: {type: string, minLength: 34, maxLength: 64, pattern: '^[a-z][a-z0-9]*_[0-9a-f]{32}$'}
    RoleCode:
      type: string
      enum: [PLATFORM_ADMIN, PLATFORM_CERT_REVIEWER, ORGANIZER_ADMIN, ORGANIZER_STAFF, FOOD_MERCHANT]
    ScopeCode: {type: string, minLength: 1, maxLength: 64, pattern: '^[A-Z][A-Z0-9_]{0,63}$'}
    AuthorizationScopeCode: {type: string, enum: [APPLICATION_REVIEW_ASSIST, ONSITE_OPERATION_ASSIST]}
    ExpectedVersion: {type: integer, format: int64, minimum: 0}
    ExpectedVersionRequest:
      type: object
      required: [expectedVersion]
      additionalProperties: false
      properties: {expectedVersion: {$ref: '#/components/schemas/ExpectedVersion'}}
    ResourceRef:
      type: object
      required: [type, ref]
      additionalProperties: false
      properties:
        type: {type: string, minLength: 1, maxLength: 64}
        ref: {$ref: '#/components/schemas/ExternalRef'}
    LoginRequest:
      type: object
      required: [loginIdentifier, password]
      additionalProperties: false
      properties:
        loginIdentifier: {type: string, minLength: 1, maxLength: 255}
        password: {type: string, minLength: 1, maxLength: 256, writeOnly: true}
    AccessToken:
      type: object
      required: [accessToken, tokenType, expiresIn]
      additionalProperties: false
      properties:
        accessToken: {type: string, minLength: 1}
        tokenType: {type: string, enum: [Bearer]}
        expiresIn: {type: integer, format: int64, minimum: 1}
    LoginResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data:
          allOf:
            - {$ref: '#/components/schemas/AccessToken'}
            - type: object
              required: [context]
              properties:
                context: {$ref: '#/components/schemas/CurrentContext'}
        requestId: {type: string, maxLength: 128}
    RefreshResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data:
          allOf:
            - {$ref: '#/components/schemas/AccessToken'}
            - type: object
              required: [context]
              properties:
                context: {$ref: '#/components/schemas/CurrentContext'}
        requestId: {type: string, maxLength: 128}
    CurrentContext:
      type: object
      required: [accountRef, role, scopeConfirmed]
      additionalProperties: false
      properties:
        accountRef: {$ref: '#/components/schemas/ExternalRef'}
        role: {$ref: '#/components/schemas/RoleCode'}
        organizer:
          oneOf:
            - {$ref: '#/components/schemas/ResourceRef'}
            - {type: 'null'}
        market:
          oneOf:
            - {$ref: '#/components/schemas/ResourceRef'}
            - {type: 'null'}
        currentReviewerAssignment:
          oneOf:
            - {$ref: '#/components/schemas/ResourceRef'}
            - {type: 'null'}
        scopeConfirmed: {type: boolean}
    OrganizerMember:
      type: object
      required: [memberRef, accountRef, organizerRef, effectiveAt, current, version]
      additionalProperties: false
      properties:
        memberRef: {$ref: '#/components/schemas/ExternalRef'}
        accountRef: {$ref: '#/components/schemas/ExternalRef'}
        organizerRef: {$ref: '#/components/schemas/ExternalRef'}
        effectiveAt: {type: string, format: date-time}
        expiresAt: {type: [string, 'null'], format: date-time}
        revokedAt: {type: [string, 'null'], format: date-time}
        current: {type: boolean}
        version: {$ref: '#/components/schemas/ExpectedVersion'}
    MarketAuthorization:
      type: object
      required: [authorizationRef, marketRef, memberRef, scopeCode, effectiveAt, current, version]
      additionalProperties: false
      properties:
        authorizationRef: {$ref: '#/components/schemas/ExternalRef'}
        marketRef: {$ref: '#/components/schemas/ExternalRef'}
        memberRef: {$ref: '#/components/schemas/ExternalRef'}
        scopeCode: {$ref: '#/components/schemas/AuthorizationScopeCode'}
        effectiveAt: {type: string, format: date-time}
        expiresAt: {type: [string, 'null'], format: date-time}
        revokedAt: {type: [string, 'null'], format: date-time}
        current: {type: boolean}
        version: {$ref: '#/components/schemas/ExpectedVersion'}
    ReviewerAssignment:
      type: object
      required: [assignmentRef, marketRef, memberRef, assignedAt, current, version]
      additionalProperties: false
      properties:
        assignmentRef: {$ref: '#/components/schemas/ExternalRef'}
        marketRef: {$ref: '#/components/schemas/ExternalRef'}
        memberRef: {$ref: '#/components/schemas/ExternalRef'}
        assignedAt: {type: string, format: date-time}
        endedAt: {type: [string, 'null'], format: date-time}
        current: {type: boolean}
        version: {$ref: '#/components/schemas/ExpectedVersion'}
    Notification:
      type: object
      required: [notificationRef, typeCode, title, availableAt]
      additionalProperties: false
      properties:
        notificationRef: {$ref: '#/components/schemas/ExternalRef'}
        typeCode: {$ref: '#/components/schemas/ScopeCode'}
        title: {type: string, minLength: 1, maxLength: 200}
        summary: {type: [string, 'null'], maxLength: 500}
        target:
          oneOf:
            - {$ref: '#/components/schemas/ResourceRef'}
            - {type: 'null'}
        availableAt: {type: string, format: date-time}
        readAt: {type: [string, 'null'], format: date-time}
    TodoItem:
      type: object
      required: [todoRef, typeCode, state, title, version]
      additionalProperties: false
      properties:
        todoRef: {$ref: '#/components/schemas/ExternalRef'}
        typeCode: {$ref: '#/components/schemas/ScopeCode'}
        state: {$ref: '#/components/schemas/TodoState'}
        title: {type: string, minLength: 1, maxLength: 200}
        summary: {type: [string, 'null'], maxLength: 500}
        target:
          oneOf:
            - {$ref: '#/components/schemas/ResourceRef'}
            - {type: 'null'}
        dueAt: {type: [string, 'null'], format: date-time}
        acknowledgedAt: {type: [string, 'null'], format: date-time}
        version: {$ref: '#/components/schemas/ExpectedVersion'}
    HistoryEntry:
      type: object
      required: [auditRef, actionCode, resultCode, occurredAt]
      additionalProperties: false
      properties:
        auditRef: {$ref: '#/components/schemas/ExternalRef'}
        actionCode: {$ref: '#/components/schemas/ScopeCode'}
        resultCode: {$ref: '#/components/schemas/ScopeCode'}
        actorRole: {type: [string, 'null'], maxLength: 64}
        reasonCode: {type: [string, 'null'], maxLength: 64}
        occurredAt: {type: string, format: date-time}
        version: {type: [integer, 'null'], format: int64, minimum: 0}
    HistoryListResponse:
      type: object
      required: [data, page, requestId]
      additionalProperties: false
      properties:
        data: {type: array, items: {$ref: '#/components/schemas/HistoryEntry'}}
        page: {$ref: '#/components/schemas/Page'}
        requestId: {type: string, maxLength: 128}
    Page:
      type: object
      required: [size]
      additionalProperties: false
      properties:
        nextAfter: {type: [string, 'null'], maxLength: 256}
        size: {type: integer, minimum: 0, maximum: 100}
    CurrentContextResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data: {$ref: '#/components/schemas/CurrentContext'}
        requestId: {type: string, maxLength: 128}
    MemberResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data: {$ref: '#/components/schemas/OrganizerMember'}
        requestId: {type: string, maxLength: 128}
    MemberListResponse:
      type: object
      required: [data, page, requestId]
      additionalProperties: false
      properties:
        data: {type: array, items: {$ref: '#/components/schemas/OrganizerMember'}}
        page: {$ref: '#/components/schemas/Page'}
        requestId: {type: string, maxLength: 128}
    AuthorizationResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data: {$ref: '#/components/schemas/MarketAuthorization'}
        requestId: {type: string, maxLength: 128}
    ReviewerResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data: {$ref: '#/components/schemas/ReviewerAssignment'}
        requestId: {type: string, maxLength: 128}
    NotificationListResponse:
      type: object
      required: [data, page, requestId]
      additionalProperties: false
      properties:
        data: {type: array, items: {$ref: '#/components/schemas/Notification'}}
        page: {$ref: '#/components/schemas/Page'}
        requestId: {type: string, maxLength: 128}
    TodoResponse:
      type: object
      required: [data, requestId]
      additionalProperties: false
      properties:
        data: {$ref: '#/components/schemas/TodoItem'}
        requestId: {type: string, maxLength: 128}
    TodoListResponse:
      type: object
      required: [data, page, requestId]
      additionalProperties: false
      properties:
        data: {type: array, items: {$ref: '#/components/schemas/TodoItem'}}
        page: {$ref: '#/components/schemas/Page'}
        requestId: {type: string, maxLength: 128}
    GrantMemberRequest:
      type: object
      required: [accountRef, effectiveAt]
      additionalProperties: false
      properties:
        accountRef: {$ref: '#/components/schemas/ExternalRef'}
        effectiveAt: {type: string, format: date-time}
        expiresAt: {type: [string, 'null'], format: date-time}
    GrantAuthorizationRequest:
      type: object
      required: [memberRef, authorizationScopeCode, effectiveAt]
      additionalProperties: false
      properties:
        memberRef: {$ref: '#/components/schemas/ExternalRef'}
        authorizationScopeCode: {$ref: '#/components/schemas/AuthorizationScopeCode'}
        effectiveAt: {type: string, format: date-time}
        expiresAt: {type: [string, 'null'], format: date-time}
    AssignReviewerRequest:
      type: object
      required: [memberRef, assignedAt, changeReason]
      additionalProperties: false
      properties:
        memberRef: {$ref: '#/components/schemas/ExternalRef'}
        assignedAt: {type: string, format: date-time}
        changeReason: {type: string, minLength: 1, maxLength: 500}
        expectedVersion: {$ref: '#/components/schemas/ExpectedVersion'}
    RevokeRequest:
      type: object
      required: [expectedVersion, reason]
      additionalProperties: false
      properties:
        expectedVersion: {$ref: '#/components/schemas/ExpectedVersion'}
        reason: {type: string, minLength: 1, maxLength: 500}
    TodoState: {type: string, enum: [PENDING, COMPLETED, TRANSFERRED]}
    Error:
      type: object
      required: [code, message, requestId]
      additionalProperties: false
      properties:
        code: {type: string, minLength: 1, maxLength: 64}
        message: {type: string, minLength: 1, maxLength: 200}
        requestId: {type: string, maxLength: 128}
        fieldErrors:
          type: array
          items:
            type: object
            required: [field, code]
            additionalProperties: false
            properties:
              field: {type: string, maxLength: 128}
              code: {type: string, maxLength: 64}
  responses:
    LoginSucceeded:
      description: 五类既有角色之一登录成功；Refresh Token 通过 Set-Cookie 返回
      headers:
        Set-Cookie: {schema: {type: string}, description: HttpOnly/Secure Refresh 与 CSRF Cookie}
      content: {application/json: {schema: {$ref: '#/components/schemas/LoginResponse'}}}
    TokenRefreshed:
      description: Refresh 已轮换并签发新的 Access Token；新的 Refresh 通过 Set-Cookie 返回
      headers:
        Set-Cookie: {schema: {type: string}, description: 轮换后的 HttpOnly/Secure Refresh 与 CSRF Cookie}
      content: {application/json: {schema: {$ref: '#/components/schemas/RefreshResponse'}}}
    AuthenticationFailed: {description: 凭据、账户状态或固定上下文不可用；不披露账户/角色/组织存在性, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    RefreshRejected: {description: Refresh 缺失、无效、过期或重放；重放会撤销整个 Token 家族, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    CsrfRejected: {description: CSRF Cookie/Header 校验失败, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    CurrentContext:
      description: 当前固定身份和最小业务范围
      content: {application/json: {schema: {$ref: '#/components/schemas/CurrentContextResponse'}}}
    MemberList:
      description: 本组织授权范围内的最小成员列表
      content: {application/json: {schema: {$ref: '#/components/schemas/MemberListResponse'}}}
    MemberCreated:
      description: 成员授权已建立
      headers:
        Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
      content: {application/json: {schema: {$ref: '#/components/schemas/MemberResponse'}}}
    MemberView:
      description: 撤回后的成员当前视图
      headers:
        Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
      content: {application/json: {schema: {$ref: '#/components/schemas/MemberResponse'}}}
    AuthorizationCreated:
      description: 活动授权已建立
      headers:
        Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
      content: {application/json: {schema: {$ref: '#/components/schemas/AuthorizationResponse'}}}
    AuthorizationView:
      description: 撤回后的活动授权当前视图
      headers:
        Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
      content: {application/json: {schema: {$ref: '#/components/schemas/AuthorizationResponse'}}}
    ReviewerCreated:
      description: 当前活动责任人已指定
      headers:
        Idempotency-Replayed: {$ref: '#/components/headers/IdempotencyReplayed'}
      content: {application/json: {schema: {$ref: '#/components/schemas/ReviewerResponse'}}}
    NotificationList:
      description: 当前账户可见的通知最小列表
      content: {application/json: {schema: {$ref: '#/components/schemas/NotificationListResponse'}}}
    TodoList:
      description: 当前账户当前责任范围内的待办最小列表
      content: {application/json: {schema: {$ref: '#/components/schemas/TodoListResponse'}}}
    TodoView:
      description: 待办处理标记已更新
      content: {application/json: {schema: {$ref: '#/components/schemas/TodoResponse'}}}
    HistoryList:
      description: 资源限定、范围过滤后的最小历史记录
      content: {application/json: {schema: {$ref: '#/components/schemas/HistoryListResponse'}}}
    Unauthenticated: {description: 未认证或 Token 不可用, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    Forbidden: {description: 已认证但能力不足, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    ForbiddenOrNotFound: {description: 不暴露私有目标存在性, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    ValidationFailed: {description: 请求校验失败, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    Conflict: {description: 并发/幂等/唯一约束冲突, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    RequiredTodoUnavailable: {description: 关键责任待办无法与业务事实同事务落库，业务事务已回滚, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    ReviewerNotAuthorized: {description: 被指定人员不是当前有效授权成员, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
    ContextUnavailable: {description: 当前范围缺失或歧义, content: {application/json: {schema: {$ref: '#/components/schemas/Error'}}}}
```

### C.3 Slice 0 响应和验证补充

除二进制、SSE、流式响应等明确例外外，所有成功 JSON 响应采用 C.0 的 `Result<T>`；`data` 只返回：

- 当前上下文：账户外部引用、一个固定当前角色、组织/活动最小引用、当前责任摘要；不返回凭据和完整授权图；
- 成员：外部引用、组织归属、有效时间、当前标记、版本和最小目标摘要；组织成员不返回或接受成员范围代码。活动授权：外部引用、活动归属、`APPLICATION_REVIEW_ASSIST`/`ONSITE_OPERATION_ASSIST` 之一、有效时间、当前标记、版本和最小目标摘要；责任：外部引用、责任成员、有效时间、当前标记、版本和最小目标摘要；
- 通知/待办：外部引用、类型、最小标题/摘要、目标外部引用、期限/读取/处理标记；不返回跨租户标题、附件、文件地址或原件。

请求验证由三层分工：

1. OpenAPI/Bean Validation：格式、长度、必填、时间格式、枚举和 `additionalProperties=false`；外部引用必须符合类型前缀加 32 位小写十六进制；`pageNum` 默认 1，`pageSize` 默认 10、最大 100；
2. Service：账户/组织/活动/成员关系、角色、固定上下文、有效期、当前责任、版本、范围和状态；认证 Service 负责凭据、Refresh 轮换、CSRF 和会话家族状态；
3. MySQL：PK、FK、UNIQUE、NOT NULL、当前唯一、审计事件唯一、关键待办事件唯一和 Refresh 哈希/家族事实唯一。

认证响应只把 Access Token 放入 JSON；登录/刷新通过 `Set-Cookie` 写入 Refresh/CSRF Cookie。关键责任待办在触发业务动作的同一事务写入 `todo_item`，通知投递失败只影响 `notification` 的失败状态/告警，不改变业务响应；关键待办落库失败对应 `503 REQUIRED_TODO_UNAVAILABLE`。

三个历史路径均为资源限定查询：路径中的组织/活动和资源外部引用必须先解析并通过当前范围门禁，查询只返回 `HistoryEntry` 的动作、结果、最小角色快照、原因和时间；禁止客户端传 `tenantId`、任意 `targetType`、原始审计内容或导出范围。

## C.4 JWT Security 方案在 OpenAPI 中的表达

`bearerAuth` 表达 RS256 Access JWT；`refreshCookie` 表达 Refresh JWT 只能通过 Cookie 传输，刷新和退出额外要求 `X-CSRF-Token`。以下安全语义沿用旧正式冻结合同；响应和分页按 C.0 新正式合同替换，实际 OpenAPI 仍待后续同步：

- `/auth/login` 为公开路径，只接收登录标识和密码；成功返回 Access Token、固定当前上下文，并通过 `Set-Cookie` 返回生产属性为 HttpOnly/Secure/SameSite=Strict/Path=/api/v1/auth/无 Domain 的 Refresh/CSRF Cookie；失败统一 `401 AUTHENTICATION_FAILED`。
- `/auth/refresh` 验证 Cookie 中的 RS256 Refresh JWT，按 `jti`/哈希锁定并轮换 `auth_refresh_token`，Access TTL 固定 15 分钟，Refresh family 绝对有效期固定 7 天且轮换不延长；成功返回新 Access Token 和新的 Cookie；重放统一 `401 REFRESH_REJECTED` 并撤销 Token 家族。
- `/auth/logout` 校验当前 Refresh/CSRF 和 `Idempotency-Key`、撤销 Token 家族并清除 Cookie；重复退出为 `204`，CSRF 失败为 `403`，并通过 `Idempotency-Replayed` Header 表达回放状态。
- 受保护资源必须使用 `bearerAuth`；客户端声明的 role/organizer/market/tenantId 不进入授权合同。Access `sid`、账户状态、五角色、成员/活动授权和当前责任均由 MySQL 回源裁决。
- 所有安全重试业务写操作均要求 `Idempotency-Key`，服务端 SHA-256 哈希在 MySQL 保留 7 天；回放只写 `Idempotency-Replayed: true|false`，不修改业务响应 body。

`/api/v1` 为 Slice 0 正式前缀；`pageNum` 默认 1，`pageSize` 默认 10、最大 100；HTTP 422 仅用于结构合法但业务前置不满足，隐藏对象/跨租户始终使用中性 404。

## C.5 最小接口示例

示例只用于说明 C.0 新候选响应包络、响应头和最小披露，不代表真实账户、组织、活动或 Token。

```http
POST /api/v1/auth/login HTTP/1.1
Content-Type: application/json

{"loginIdentifier":"organizer_admin_demo","password":"<password>"}
```

```http
HTTP/1.1 200 OK
Set-Cookie: refresh_token=<opaque-jwt>; Path=/api/v1/auth; HttpOnly; Secure; SameSite=Strict
Set-Cookie: csrf_token=<csrf-value>; Path=/api/v1/auth; Secure; SameSite=Strict
X-Request-Id: req_demo_login
Content-Type: application/json

{"code":200,"msg":"success","data":{"accessToken":"<access-jwt>","tokenType":"Bearer","expiresIn":900,"context":{"accountRef":"acct_0123456789abcdef0123456789abcdef","role":"ORGANIZER_ADMIN","organizer":{"type":"organizer","ref":"org_11111111111111111111111111111111"},"market":null,"currentReviewerAssignment":null,"scopeConfirmed":true}}}
```

```http
POST /api/v1/auth/refresh HTTP/1.1
Cookie: refresh_token=<refresh-jwt>; csrf_token=<csrf-value>
X-CSRF-Token: <csrf-value>
```

```http
GET /api/v1/me/context HTTP/1.1
Authorization: Bearer <access-token>
```

```json
{
  "code": 200,
  "msg": "success",
  "data": {
    "accountRef": "acct_0123456789abcdef0123456789abcdef",
    "role": "ORGANIZER_ADMIN",
    "organizer": {"type": "organizer", "ref": "org_11111111111111111111111111111111"},
    "market": {"type": "market", "ref": "mkt_22222222222222222222222222222222"},
    "currentReviewerAssignment": null,
    "scopeConfirmed": true
  }
}
```

```http
POST /api/v1/markets/mkt_22222222222222222222222222222222/reviewer-assignments HTTP/1.1
Authorization: Bearer <access-token>
Idempotency-Key: idem_demo_001
Content-Type: application/json

{"memberRef":"mem_33333333333333333333333333333333","assignedAt":"2026-08-14T10:00:00+08:00","changeReason":"本场活动责任交接","expectedVersion":3}
```

```json
{
  "code": 404001,
  "msg": "目标不可访问。",
  "data": null
}
```

最后一个响应同时返回 `X-Request-Id: req_demo_002` 响应头，可表示“B 组织对象存在但 A 无权”与“目标引用不存在”，不得通过错误差异泄露对象存在性；`FORBIDDEN_OR_NOT_FOUND` 作为服务端稳定语义映射到示例整数码，不进入响应体。

```http
GET /api/v1/markets/mkt_22222222222222222222222222222222/reviewer-assignments/asg_44444444444444444444444444444444/history?pageNum=1&pageSize=10 HTTP/1.1
Authorization: Bearer <access-token>
```

```json
{"code":200,"msg":"success","data":{"records":[{"auditRef":"aud_55555555555555555555555555555555","actionCode":"ACTIVITY_REVIEWER_ASSIGNED","resultCode":"SUCCESS","actorRole":"ORGANIZER_ADMIN","reasonCode":"HANDOVER","occurredAt":"2026-08-14T10:00:00+08:00","version":3}],"total":1,"pageNum":1,"pageSize":10,"pages":1}}
```

历史查询响应同时返回 `X-Request-Id: req_demo_history` 响应头。

---

# D. 测试合同

## D.1 测试环境和分层

- 单元测试：`ScopeGuard`、当前上下文解析、有效期、角色/成员/活动授权交集、错误分类、幂等指纹和通知事件装配；不以 Mock 证明 MySQL 约束、Flyway 或 JWT 过滤器。
- API/安全测试：Spring MVC/MockMvc 或当前项目等价 HTTP 边界；使用经过测试的 JWT Access/Refresh、Cookie/CSRF 和 MySQL 会话撤销配置，覆盖五类角色登录、刷新轮换、退出失效、401/403/中性 404、响应字段和错误披露。
- 数据库集成测试：真实 MySQL 环境执行 Flyway V1→V2、实体映射、FK/UNIQUE/当前唯一、事务和并发；不能只用内存数据库替代。
- 事务后支持测试：使用可控的通知投递替身，使其明确抛出失败，验证业务事实、事务内审计和关键 `todo_item` 已提交且未被回滚；再单独让事务内关键待办写入失败，验证业务整体回滚。
- 测试夹具：至少 A、B 两个组织范围；A/B 各有管理员、工作人员、可用市集锚点和活动授权；平台管理员、平台认证审核员、食品商户和游客边界均有独立身份/请求情境。`organizer`/`food_market` 夹具只向 Slice 0 真实 MySQL 锚点表装载行，生产代码仍必须通过 Mapper 解析，不能以 fixture、内存 map 或客户端传入值代替事实源。

## D.2 必要测试合同

| 编号 | 类别 | 前置与动作 | 必须观察到的结果 |
|---|---|---|---|
| S0-AUTH-001 | happy path | 分别用 `PLATFORM_ADMIN`、`PLATFORM_CERT_REVIEWER`、`ORGANIZER_ADMIN`、`ORGANIZER_STAFF`、`FOOD_MERCHANT` 的有效账户调用 `/auth/login` | 五类角色均可 `200`；Access 使用 RS256、RSA >=2048 bit、必需 `kid` 且 TTL=15 分钟；返回固定当前上下文；Refresh family 绝对有效期=7 天；生产 Cookie 为 HttpOnly/Secure/SameSite=Strict/Path=/api/v1/auth/无 Domain |
| S0-AUTH-002 | validation | 登录缺少标识/密码、未知字段、超长值；Refresh/退出缺少 CSRF 或 Cookie | 登录 `400 VALIDATION_FAILED`；刷新/退出 `403 CSRF_REJECTED` 或中性 `401`；不写入成功认证事实 |
| S0-AUTH-003 | unauthenticated | 错误密码、禁用账户、无五角色授予、当前组织上下文缺失/歧义、伪造/过期/错误类型 JWT | 登录统一 `401 AUTHENTICATION_FAILED`，受控请求 `401 UNAUTHENTICATED`；不泄露账户、角色、组织或活动存在性 |
| S0-AUTH-004 | refresh rotation | 使用有效 Refresh 刷新一次，再重放旧 Refresh；并发刷新同一家族；轮换接近第 7 天时继续刷新 | 首次只产生一条新当前记录和新 Access；旧 Token 重放 `401 REFRESH_REJECTED` 并撤销整个家族；新 Token 继承原 family 绝对过期点，不能把生命周期延长；不存在双活跃轮换结果 |
| S0-AUTH-005 | logout | 登录后调用退出，随后用旧 Access/Refresh 访问/刷新，并重复退出 | Cookie 被清除；旧 Access 因 `sid` 无活跃 MySQL 会话而 `401`；旧 Refresh `401`；同一会话重复退出 `204`；Logout/Refresh 使用 32 bytes 随机、绑定 family 的签名 double-submit CSRF，缺失/不匹配为 `403` |
| S0-AUTH-006 | role/scope violation | 客户端在 JWT 或请求中伪造角色、`organizerRef`、`marketRef`、`tenantId`、当前责任声明 | 服务端忽略自报声明，按 MySQL 当前角色/成员/活动授权/责任裁决；越权为 `403` 或中性 `404`，不扩大范围 |
| S0-AUTH-007 | security profile | 生产 profile 与 local profile 分别检查 Refresh/CSRF Cookie 和密钥来源 | 生产只接受 HttpOnly/Secure/SameSite=Strict/Path=/api/v1/auth/无 Domain；只有 localhost HTTP local profile 可 `Secure=false`；JWT 私钥不在仓库，旧公钥保留至相关 family 最长有效期 |
| S0-IAM-001 | happy path | 有效账户 + 五个固定角色之一访问 `/me/context` | 返回当前固定角色和最小有效组织/活动摘要；无密码、Token、其他租户授权图 |
| S0-IAM-002 | happy path | A 组织管理员建立工作人员成员关系、授予 A 活动授权、指定责任人 | 三个当前视图和三类成功审计均产生；责任事件的关键待办与业务同事务提交可查，提交后通知可独立出现 |
| S0-IAM-003 | validation | 缺少 `accountRef`/原因，非法日期、负版本、未知字段、过长说明；活动授权提交未知范围代码 | `400 VALIDATION_FAILED`，不写业务记录，不写成功审计；活动授权范围只接受两个批准代码 |
| S0-IAM-004 | unauthenticated | 无 Bearer、签名无效、过期或不可可信验证的 Access Token | `401 UNAUTHENTICATED`；不执行 Mapper 业务写入；按安全事件规则保留必要拒绝审计 |
| S0-IAM-005 | unauthorized | 工作人员/商户/认证审核员尝试建立或撤回组织成员 | `403 FORBIDDEN`；不泄露组织成员或账户详情；不产生业务成功记录 |
| S0-IAM-006 | role/scope | A 管理员使用 B 的 `organizerRef`、B 的活动授权或 B 的成员引用 | 中性 `404 FORBIDDEN_OR_NOT_FOUND`；A 不能读/写 B，计数不含 B |
| S0-IAM-007 | reviewer responsibility | A 工作人员有活动协助授权但不是当前责任人，执行未来活动最终动作替身 | 被 `REVIEWER_NOT_CURRENT`/`REVIEWER_NOT_AUTHORIZED` 阻断；不新增活动审核角色 |
| S0-IAM-008 | revocation | 撤回 A 工作人员成员或活动授权后再次执行同一受控动作 | 后续请求失败；撤回前审计、操作和责任期间仍可追溯，不能删除/覆盖旧历史 |
| S0-TEN-001 | A/B isolation | A 身份分别请求 B 的成员、授权、责任、通知、待办和审计目标 | 统一中性响应；列表、未读数、分页总数不泄露 B；成功数据只来自 A |
| S0-TEN-002 | object existence | A 请求真实存在的 B `memberRef` 与不存在的随机 `memberRef` | 状态码、错误码、消息形状、响应大小级别保持中性，不证明 B 对象存在 |
| S0-TEN-003 | error/side-channel | 通过名称、外部引用、分页、空列表、未读数或统计探测 B | 不返回 B 名称、计数、范围键、授权状态、通知标题或审计事实 |
| S0-TEN-004 | anchor source | 在真实 MySQL 的 `organizer`/`food_market` 中分别装载 A/B 锚点；A 使用 B `marketRef`、错误组织/活动组合和随机引用调用授权/责任接口 | 生产 Mapper 只以 MySQL 锚点解析范围；B 或归属不一致统一中性 `404`；不得从 fixture、内存 map 或客户端 `tenantId` 得出成功 |
| S0-DB-001 | DB constraint | 插入重复 `account_ref`/业务外部引用、重复当前授权/责任、重复通知/待办来源事件 | 数据库唯一约束拒绝；异常转受控 `409 CONFLICT`；无半提交审计 |
| S0-DB-002 | DB constraint | 删除被引用账户/成员，或写入不存在的 V1 账户 | FK 拒绝；服务不吞异常、不假报成功 |
| S0-DB-003 | Flyway | 空库执行 V1→V2；有 V1 的库执行 V2；迁移重复/失败 | 顺序、校验和、对象、索引正确；V1 未被改写；失败停止，不执行破坏性 clean |
| S0-DB-004 | DB constraint | 插入不存在组织的成员、组织/活动不匹配的授权/责任、无效 Refresh 家族/重复 Token 哈希、组织成员范围字段 | `organizer`/`food_market` 外键、复合外键、Refresh 唯一约束拒绝；`organizer_member` 不存在成员范围列；不形成跨租户事实或双活跃会话 |
| S0-DB-005 | DB constraint | 写入非法外部引用、非法授权范围、非法时间/状态/范围组合；检查当前唯一生成列和约束元数据 | 命名 `CHECK` 全部为 `ENFORCED` 并拒绝非法值；`current_unique_marker` 的 STORED 表达式只对当前记录生成 `1`，非当前记录为 `NULL`；当前唯一约束仍生效 |
| S0-DB-006 | data migration | 空库/已有 V1 库执行 account_ref 回填；检查新建引用格式及是否可由内部 ID/登录标识推导 | 回填使用 MySQL `RANDOM_BYTES(16)`，最终为 `acct_`+32 位小写十六进制；唯一、CHECK、NOT NULL 均在回填后建立；无推导式引用 |
| S0-AUD-001 | audit | 成员授权、撤回、活动授权、责任指定、Todo acknowledge 成功 | 每个关键动作与业务事实同事务追加：主体、当时角色快照、目标、组织/活动范围、前后版本、结果、原因、时间、requestId |
| S0-AUD-002 | audit negative | A 尝试访问 B、撤权后再次操作、并发冲突、幂等异语义 | 记录拒绝/冲突类别但不记录 B 的敏感详情；旧授权/责任审计仍保留 |
| S0-AUD-003 | audit failure | 让 `RequiredAuditService` 写入失败 | 业务事实事务整体回滚；客户端收到受控系统失败，不得出现无审计的成功关系 |
| S0-AUD-004 | audit read | A 管理员读取 A 成员、A 活动授权和 A 责任指定的三个 `/history` 路径 | `200` 的 `Result<XxxListVO>` 只返回资源限定的动作/结果/最小角色/原因/时间；按 `pageNum`、`pageSize`、时间和动作过滤；响应头含 `X-Request-Id`；不返回万能审计数据 |
| S0-AUD-005 | audit read isolation | A 读取 B 的成员/授权/责任历史和随机引用 | 统一 `403/404` 合同；不泄露 B 对象是否存在、全局审计数量或其他租户 actor 详情 |
| S0-AUD-006 | audit scope | 工作人员、商户、认证审核员分别访问不属于其原始授权范围的历史；尝试 `targetType`、`tenantId` 或 `/audit/all` | 角色/原范围门禁生效；无通用审计入口；请求参数被拒绝或忽略为 `400/403`，不扩大读取范围 |
| S0-AUD-007 | audit security | 登录成功/失败、Refresh 轮换/重放、退出和会话撤销 | 产生必要认证审计；只记录主体、结果、时间、requestId 和受控原因，不记录密码、Access/Refresh 原文、Cookie 或密钥 |
| S0-NOT-001 | notice | 成员/授权/责任提交成功后读取本人通知和待办 | 关键责任待办在原业务事务内提交并可通过 `/me/todos` 查到；提交后再尝试创建最小系统内通知；接收范围与当前授权一致 |
| S0-NOT-002 | notice failure | 业务事务提交后让通知创建/投递替身抛出异常 | 成员/授权/责任业务事实、事务内审计和关键 `todo_item` 仍提交；原请求不因通知失败回滚；通知失败类别独立留痕/告警 |
| S0-NOT-003 | notice isolation | A 失权后读取旧通知，或 A 请求 B 通知引用 | 旧通知详情按当前授权重新校验后不可见；B 通知不出现在 A 的列表/未读数 |
| S0-NOT-004 | required todo failure | 在成员/授权/责任事务内让关键 `todo_item` 插入失败 | 业务事实和事务内审计整体回滚；返回 `503 REQUIRED_TODO_UNAVAILABLE`；不得通过提交后通知补建或假报成功 |
| S0-CON-001 | concurrency | 两个管理员同时指定同一活动不同责任人 | 只能一条当前责任；另一请求为 `409 CONCURRENCY_CONFLICT` 或经正式重试后形成明确后继，不出现双当前 |
| S0-CON-002 | concurrency | 同一成员/活动授权同时撤回，或同一待办同时 acknowledge | 版本冲突可观察；无重复撤回、无错误完成、无丢失审计 |
| S0-IDEM-001 | idempotency | 同一账户/范围/动作在 7 天内重复提交同一 `Idempotency-Key` 和同语义请求 | 只形成一份关系/责任/审计事实；首次响应 `Idempotency-Replayed: false`，回放响应 `Idempotency-Replayed: true`；业务响应 body 不变 |
| S0-IDEM-002 | idempotency | 同一 key 改变目标、范围或请求字段 | `409 IDEMPOTENCY_KEY_CONFLICT`；不形成第二份业务事实 |
| S0-API-001 | API contract | 验证 `/api/v1` 下 16 条候选路径的 method/path/header/query/body/response/security/status | 按新正式合同完成实际同步后 OpenAPI 校验通过；`pageNum` 默认 1，`pageSize` 默认 10、最大 100；JSON 使用 `Result<T>`，成功/失败均有 `X-Request-Id`；安全重试写操作强制 `Idempotency-Key`，最大 128 字符；422 只表示业务前置不满足，隐藏对象/跨租户为中性 404；不接受 `tenantId`、客户端角色、客户端责任人或任意 `newStatus` |
| S0-API-002 | response security | 对未认证、无权、跨范围和真实不存在目标分别请求 | 私有目标最小披露；错误体仅有整数 `code`、中性 `msg`、`data: null`，响应头含 `X-Request-Id`；不含 SQL、表名、堆栈、内部主键、Token、文件地址或跨租户细节 |

## D.3 测试通过门槛

1. V1/V2 真实 MySQL 迁移、约束、Mapper SQL、事务和当前唯一性均有实际执行证据；Mock 不能替代这些证据。
2. 任何 A/B 隔离用例失败，Slice 0 不得判定为通过。
3. 任何关键业务成功但缺少事务内审计，Slice 0 不得判定为通过。
4. 通知失败用例必须证明业务结果、关键待办和事务内审计不回滚；关键待办写入失败则必须证明业务结果整体回滚；这不等同于证明未来多渠道通知投递可靠性。
5. JWT 必须实际验证 RS256、RSA >=2048 bit、`kid`、Access 15 分钟 TTL、Refresh family 7 天绝对期限/不延长、Cookie/CSRF 属性和 MySQL 会话撤销；不得用默认 Spring Security 用户或 Redis Session 冒充通过，私钥不得进入仓库。
6. `DESIGN_PHASE_TEST_EXECUTION=NOT_RUN`。设计阶段未执行后端实现测试属于正常状态，不影响本实施设计包已经批准；后端实现工作包必须执行 D 节规定的全部必要测试，后端接口只有通过 Chat 后端验收后才能冻结。

---

# 精简审查摘要

| 项目 | 批准结论 |
|---|---|
| `SCOPE` | Slice 0：IAM、ORG-STAFF、TENANT、NOTICE、AUDIT；不进入 Slice 1 业务实现 |
| `DOCUMENT_VERSION` | `1.0` |
| `DOCUMENT_STATUS` | `FORMALLY_APPROVED` |
| `CHAT_INDEPENDENT_REVIEW` | `A` |
| `DESIGN_APPROVAL` | `PASS` |
| `AFFECTED_TABLES` | 现有 `user_account`/`business_role`/`account_role`（`account_ref` 和当前角色索引前向增量）；新增 `organizer`、`food_market`、`auth_refresh_token`、`organizer_member`、`market_authorization`、`activity_reviewer_assignment`、`notification`、`todo_item`、`audit_log`；不新增 `tenant`、Slice 1 生命周期表、Outbox/MQ 表 |
| `API_COUNT` | 16 条外部方法/路径操作候选（15 个路径模板）；8 个正式操作组/扩展来源；2 个内部契约；包含五类角色认证 3 条和三个资源限定历史查询，不含 `/audit/all` 或后续业务接口 |
| `OPEN_DECISIONS` | `NONE`；Chat 已批准的 6 项正式决定全部同步落盘 |
| `OWNED_DEFECT` | `0`（Chat 复核结论） |
| `ASSUMPTIONS` | V1 先成功；MySQL/InnoDB、`DATETIME(6)`、服务端 UTC 和当前 `mapper/` 基线继续有效；生产锚点通过受控初始化/管理数据流程预置到已批准的 `organizer`/`food_market` 同表，Slice 0 不提供其生命周期 API；测试只向同一 MySQL 锚点表装载 A/B 数据；五个角色代码保持不变；不引入 Outbox/MQ |
| `FILES_CREATED_OR_MODIFIED` | 重命名并定向修改为 `架构与详细设计/docs/SLICE-0-实施设计包.md`；向 `架构与详细设计/docs/WORK-RESULT.md` 末尾追加一条批准落盘记录；未修改任何正式基线、代码、Flyway、OpenAPI 实现文件或测试实现 |
| `BLOCKERS` | `NONE` |
| `BACKEND_IMPLEMENTATION_AUTHORIZED` | `YES` |
| `FRONTEND_IMPLEMENTATION_AUTHORIZED` | `NO` |

## 批准结论

Slice 0 实施设计正式批准、生效；2026-08-19 统一响应、错误码、请求标识与分页同步合同亦已正式批准并冻结。允许后续按新正式合同实施 Slice 0 后端和实际 OpenAPI 并执行后端测试；前端实现尚未批准。后端实现不得自行改变本设计合同；若发现合同冲突，必须停止并返回 Chat。
