# 美食市集平台（food-market-platform）五项地基遗留问题评估与加固方案（T153）

- **任务编号**：T153（只评估与定方案，不改任何实现代码、数据库或 `docs/01`）
- **编制方与模型**：Gemini（实际执行模型：Gemini 4 Neon；实际生效推理档位：high）
- **编制日期**：2026-12-08
- **现状基线**：MySQL `8.4.11`，Flyway **V28**（T148 A 级 + T151 B 级 + T152 补修均已通过独立审查），实库 **53 张基础表**（含 `flyway_schema_history`）、**652 列**、273 索引、126 外键、172 CHECK、0 视图。
- **方案范围**：针对 T138 明确另行排期的五项地基遗留问题——（1）主体/资质认证并发 AB-BA 死锁、（2）撤权级联联动、（3）现场/公开状态机漏洞、（4）独立幂等表、（5）演示库与测试库隔离 + 空库 `V1→V28` 重放——逐项给出代码行号与实库只读证据、风险评级、修复方案、预计改动面、验收方法，以及后续执行任务拆分与逐项推理档位建议。

---

## 总览评估矩阵

| 序号 | 地基问题 | 真实性判定 | 风险评级 | 核心实锤证据摘要 | 建议迁移版本 |
|---:|---|---|---|---|---|
| **1** | 主体/资质认证并发 AB-BA 死锁 | **真实可触发** | **P0（高危）** | `reviewCertification` 走 `resolveTarget` 跳过 `merchant` 父锁：主体分支先锁 `SUBJECT` 再锁 `QUALIFICATION`（L594→L2235→L663/665→L2166/2192），资质分支先锁 `QUALIFICATION` 再锁 `SUBJECT`（L594→L2246→L627/686），形成严格 AB-BA 反向锁序。 | 无 DDL（纯代码） |
| **2** | 撤权级联联动缺失 | **存在 5 类实质缺口** | **P1（高危）** | 实库已现 **27 个**无活跃角色账号仍持有效 Refresh Token、**10 个**非有效主办方旗下市集仍处于 `OPEN`/`PUBLISHED`/`READY_TO_START`/`IN_PROGRESS`；撤销组织成员不级联撤销活动授权/审单指派/待办；商户认证失效后游客公开页未过滤或下线。 | 可选 `V30`（若增 `session_version`） |
| **3** | 现场/公开状态机漏洞 | **已核实 8 条非法跳转** | **P1（中高危）** | `OnsiteServiceImpl` 存在 4 类未拦截跳转（未开市可签到巡查、已签到可释放摊位、终态/结项后仍可改策略/建整改/复查、`WAITING_RECHECK` 可重复覆盖提交）；`MarketCloseoutServiceImpl` 存在 4 类漏洞（`decide(WITHDRAW)` 无前置态校验且不重置 `merchant_confirmed`——实库已现 5 行、`propose` 可静默把 `PUBLISHED` 打回 `PENDING`、`batchPublish` 覆写手工提案、`merchantWithdraw` 未拦跨期失效对象）。 | 无 DDL（纯代码） |
| **4** | 独立幂等表（7 天永久键碰撞） | **真实存在且临近触发** | **P0（高危）** | `IdempotencyGuardImpl:36-37` 仅查近 7 天，但 `audit_log.uq_audit_idempotency` 为永久全表唯一索引；实库已有 **6,950 条**幂等键，最早 `2026-12-02 06:18`（次日即满 7 天），满 7 天后复用同键必撞 `ERROR 1062` 炸 500/503，且并发双发无占位锁同样撞 1062。 | **`V29`**（新建 `idempotency_record` 并解除 `audit_log` 永久唯一索引） |
| **5** | 演示库与测试库隔离 + 空库重放 | **高危裸奔 + 未验证边界** | **P0（基础设施前置）** | 全部 11 个 `*IT.java` 硬编码 `@ActiveProfiles("local")` 直连 `APP_DB_URL`；`Slice0FullStackMySqlIT:151-157` 无条件 `TRUNCATE` 整库且无库名守卫；`V1→V28` 从未在空库实机重放（含 `V14` 动态 SQL、`V26` 变量平移、`V28` 9 表换主键）。 | 无生产 DDL（新建独立测试库 schema + 防呆守卫 + 演练脚本） |

---

## 一、主体/资质认证并发 AB-BA 死锁

### 1.1 现状证据（基于 V26 合表后当前真实源码）

经逐行核查 [MerchantCertificationServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantCertificationServiceImpl.java) 与 [MerchantCertificationQueryMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/merchant/MerchantCertificationQueryMapper.xml)，全模块其余双轨写入口（`submitSubjectCertification`/`submitQualificationCertification` L339–340、`submitOnboarding` L1066→1198→1238、`decideWorkbench` L1369→1387→1388、`assignWorkbench` L1446→1478→1479）均先锁 `merchant` 父行再按 **`SUBJECT → QUALIFICATION`** 顺序加锁；**唯独单轨审核入口 `reviewCertification` 破坏了统一锁序**，形成确定可触发的 **AB-BA 死锁**：

| 并发路径 | 事务边界与入口 | 第一把锁（A / B） | 第二把锁（B / A） | 锁序 |
|---|---|---|---|---|
| **Path A：主体轨审核触发单向联动** | `@Transactional(rollbackFor = Exception.class)`<br>`reviewCertification`（L590–666）传入 `scert_*` | **锁 `SUBJECT` 行**：L594 `resolveTarget("scert_*")` → L2235 `selectSubjectByRefForUpdate`（XML L254–258 `FOR UPDATE`） | **锁 `QUALIFICATION` 行**：L662–666 主体效力切换时调用 `suspendQualification`（L2166）或 `markQualificationRecheckRequired`（L2192）→ `selectCurrentQualificationForUpdate(merchantId)`（XML L261–266 `FOR UPDATE`） | **`S → Q`**（跳过 `merchant` 父锁） |
| **Path B：资质轨审核批准或人工清门禁** | `@Transactional(rollbackFor = Exception.class)`<br>`reviewCertification`（L590–711）传入 `qcert_*` | **锁 `QUALIFICATION` 行**：L594 `resolveTarget("qcert_*")` → L2246 `selectQualificationByRefForUpdate`（XML L269–273 `FOR UPDATE`） | **锁 `SUBJECT` 行**：L626–627 `APPROVED` 校验主体效力，或 L684–686 `manualGateClear` 清除门禁 → `selectCurrentSubjectForUpdate(merchantId)`（XML L246–251 `FOR UPDATE`） | **`Q → S`**（跳过 `merchant` 父锁） |

- **是否真实可触发**：**是，100% 确定可触发**。当同一商户同时处于双轨待审（例如统一入驻或主体重认期间资质也在审批）且两名审核员或自动化重试并发调用 `reviewCertification(scert_*)` 与 `reviewCertification(qcert_*)` 时：T1 持有 `SUBJECT` 行 X 锁等待 `QUALIFICATION` 行 X 锁，T2 持有 `QUALIFICATION` 行 X 锁等待 `SUBJECT` 行 X 锁，MySQL InnoDB 立即检测死锁并抛出 `ERROR 1213 (40001)` 回滚一方；此外，`requestRectification`（L728–733）同样经 `resolveTarget` 不锁 `merchant` 父行，若与 `decideWorkbench`（先锁 `merchant` 再锁 `S`/`Q`）并发，在更新 `todo_item` 或回查商户时亦存在锁等待升级风险。

### 1.2 风险评级

- **P0（高危）**：多审核员并行审单或客户端幂等重发撞并发时直接触发 MySQL 1213 死锁回滚，对外返回 503/500 且无自动重试。

### 1.3 修复方案（统一父行锁序 + 有界死锁重试双保险）

1. **核心根治：全量统一锁序 `merchant → SUBJECT → QUALIFICATION`**
   - 在 `MerchantCertificationQueryMapper` 新增只读映射 `selectMerchantIdByCertRef(String certRef)`（无锁轻查询拿到 `merchant_id`）和 `selectMerchantByIdForUpdate(Long merchantId)`（对 `merchant` 主键加 X 锁）。
   - 改造 `resolveTarget(String submissionRef)`（L2230–2257）：先无锁查询 `merchant_id`，**第一时间执行 `selectMerchantByIdForUpdate(merchantId)` 锁定商户聚合根**，再按固定顺序读取并锁目标认证行（如需双轨联动或校验，确保先 `SUBJECT` 后 `QUALIFICATION`）。
   - 核查 `MerchantCertificationServiceImpl` 全类所有 `@Transactional` 写方法，确保涉及同一商户多行写操作的入口均以 `merchant` 行锁作为唯一串行化入口（`merchant → SUBJECT → QUALIFICATION → child/todo`）。
2. **兜底防线：有界死锁重试**
   - 在 `reviewCertification` / `decideWorkbench` / `submit*` 外层（事务边界之外，绝不在同一事务内重试！）增加有界重试工具（捕获 `DeadlockLoserDataAccessException` / `CannotAcquireLockException`，最多重试 **2 次**、指数随机退避 `50ms / 150ms`），同时依赖幂等键防止重复写入。

### 1.4 预计改动面

- **数据库迁移**：无（0 迁移脚本）。
- **代码文件**：
  - [MerchantCertificationQueryMapper.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/mapper/merchant/MerchantCertificationQueryMapper.java) & [MerchantCertificationQueryMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/merchant/MerchantCertificationQueryMapper.xml)（新增 `selectMerchantIdByCertRef`、`selectMerchantByIdForUpdate`）。
  - [MerchantCertificationServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantCertificationServiceImpl.java)（重构 `resolveTarget` 及核对齐全类锁序 + 外层死锁重试）。
  - 新增并发集成测试（在隔离测试库运行）：双线程 `CountDownLatch` 并发执行 `reviewCertification(scert_*)` 与 `reviewCertification(qcert_*)` 20 轮验证 0 死锁。

### 1.5 验收方法

1. 代码静态审查：`MerchantCertificationServiceImpl` 全部调用 `select*Cert*ForUpdate` 的事务方法均先获取 `merchant` 行锁。
2. 隔离测试库并发实测：对同一商户同时发起“主体失效/恢复审核”与“资质批准/清门禁审核”各 20 轮并发请求，统计 MySQL `SHOW ENGINE INNODB STATUS` 中 `LATEST DETECTED DEADLOCK` 为 0、两路均按正确版本冲突（409）或串行成功返回、无 500/503。

---

## 二、撤权级联联动缺口评估

### 2.1 现状证据（逐入口代码核对 + 实库只读现状）

| 撤权/失效入口 | 对应源码位置 | 会话（Refresh/JWT） | 活动授权 / 审单指派 | 待办（`todo_item`）与通知跟进 | 业务参与资格（报名/现场） | 市集/摊位公开（`public`） |
|---|---|---|---|---|---|---|
| **A. 撤销账号角色 / 停用账号** | 当前仅改密有 `revokeAllActiveByAccount`（`AccountGovernanceServiceImpl.java:129`），**无统一角色撤销/停用服务入口** | **缺失**（实库实测 **`27` 个**已撤全角色账号仍持有效 `auth_refresh_token`；JWT Access Token 有效期内无法立即可撤销） | 未级联 | **缺失**（撤权审核员/工作人员名下 `PENDING` 待办无人接手） | — | — |
| **B. 撤销组织成员资格** | [OrganizerMemberServiceImpl.java:146-195](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/organization/impl/OrganizerMemberServiceImpl.java#L146-L195) | **缺失**（未撤销该成员 `auth_refresh_token`，JWT 仍携带原会话至过期） | **缺失**（未撤销名下 `is_current=1` 的 `market_authorization`；未结束 `is_current=1` 的 `activity_reviewer_assignment`） | **缺失**（未将名下 `PENDING` `todo_item` 与待跟进通知回收/转派给组织管理员） | 鉴权读时由 `ScopeGuard` 拦截（被动拦截，但指派位悬空） | — |
| **C. 撤销活动事项授权** | [MarketAuthorizationServiceImpl.java:160-213](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/market/impl/MarketAuthorizationServiceImpl.java#L160-L213) | 无需全登出（仅缩减单场权限） | **缺失**（撤销 `ORGANIZER_STAFF` 的 `APPLICATION_REVIEW_ASSIST` 时，未联动结束其在该场的 `activity_reviewer_assignment`） | **缺失**（该场 `PENDING` 审单/现场待办与跟进未转派回组织管理员） | 鉴权读时拦截 | — |
| **D. 失效主办方组织认证** | [OrganizerCertificationServiceImpl.java:357-392](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/organization/impl/OrganizerCertificationServiceImpl.java#L357-L392) | 不需踢下线（仍需登录补提交重认） | 不变 | **缺失**（未给组织管理员下发“关闭招募/核查进行中活动”待办） | **已实现惰性联动**（`ActivityAdmissionServiceImpl:498-501` 借 `organizerCursor` 触发 `REVIEW_REQUIRED`） | **缺失（实库已现 `10` 条活体孤儿）**：旗下 `food_market` 的 `application_status='OPEN'` 与 `public_status='PUBLISHED'` 未联动关闭/下线，连带摊位公示继续对游客可见 |
| **E. 失效商户主体/资质认证** | [MerchantCertificationServiceImpl.java:662-663, 2164-2188](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/merchant/impl/MerchantCertificationServiceImpl.java#L2164-L2188) | 不需踢下线（仍需登录重新提交认证） | — | 主体失效→资质重检待办**已实现**；但对进行中市集的主办方告警待办**缺失** | **已实现惰性联动**（主体→资质门禁 `SUBJECT_INVALID_SUSPENDED`；准入/现场借 `subjectCursor`/`qualificationCursor` 暂停执行） | **缺失（高危）**：[MarketCloseoutMapper.xml:96-110](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/closeout/MarketCloseoutMapper.xml#L96-L110) `publicParticipations` 未过滤双认证失效商户，失效时也未联动下线 `ACTIVE` 期 `participation_publication` |

### 2.2 风险评级

- **P1（高危）**：实库已存在 27 条已撤权账号残留有效 Refresh Token 与 10 条失效主办方仍公开/开放报名的市集；认证失效商户仍可留在游客公开页展示，违背合规与权限即时收敛原则。

### 2.3 修复方案（分入口精确级联清单）

1. **会话即时失效底座（解决入口 A / B）**：
   - 在 `user_account` 新增 `session_version BIGINT NOT NULL DEFAULT 0`（可选 `V30`）或在 Redis 维护 `revoked_before:{accountId}` 时间戳；JWT 签发写入 `sv`（session_version）claim，`JwtAuthenticationFilter` 鉴权时对比缓存/DB 的 `session_version`，不匹配立拒 `401`。
   - 任何账号停用、角色撤销、组织成员撤销，同事务调用 `authRefreshTokenMapper.revokeAllActiveByAccount(accountId, now, reason)` 并自增 `session_version`（同时写一条历史清理脚本或修复接口收敛实库 27 条孤儿 Refresh Token）。
2. **组织成员撤权级联（`OrganizerMemberServiceImpl.revoke` 同事务执行）**：
   - 级联批量撤销该 `organizer_member_id` 名下全部 `is_current=1` 的 `market_authorization`（写原因 `"MEMBER_REVOKED_CASCADE"`）；
   - 级联结束该 `organizer_member_id` 名下全部 `is_current=1` 的 `activity_reviewer_assignment`（`is_current=0, ended_at=now`），并为每个受影响市集向当前有效组织管理员创建一条 `ACTIVITY_REVIEWER_REASSIGN_REQUIRED` 待办；
   - 将该成员在该组织下所有 `todo_item(PENDING)` 与 `notification(followup_status_code='PENDING')` 的责任人转派给组织管理员（并写审计留痕）；
   - 调用会话失效（撤销 `auth_refresh_token` + 递增 `session_version`）。
3. **活动授权撤权级联（`MarketAuthorizationServiceImpl.revoke` 同事务执行）**：
   - 若撤销 `APPLICATION_REVIEW_ASSIST` 且被撤成员在同 `market_id` 持有 `is_current=1` 的 `activity_reviewer_assignment`（且其角色为 `ORGANIZER_STAFF`），同事务结束该指派并向组织管理员发改派待办；
   - 将该成员在同 `market_id` 下的 `PENDING` 待办与待跟进通知转派给组织管理员。
4. **主办方认证失效级联（`OrganizerCertificationServiceImpl.invalidate` 同事务执行）**：
   - 扫描该组织下所有未终态 `food_market`：
     - 将 `application_status = 'OPEN'` 的市集自动停止报名（`application_status = 'CLOSED'`，追加 `food_market_lifecycle_history` 与审计，原因码 `ORGANIZER_CERT_INVALIDATED`）；
     - 将 `public_status = 'PUBLISHED'` 的市集自动撤回公开（`public_status = 'WITHDRAWN'`，追加 `food_market_publication_history` 与审计），由此通过既有公开查询门禁联动下线全部关联摊位公开；
     - 为组织管理员下发待办与通知。
5. **商户双认证失效级联（`MerchantCertificationServiceImpl` + `MarketCloseoutMapper.xml` 双重兜底）**：
   - **主动下线**：当商户主体或资质由 `APPROVED_VALID` 变为非有效（或资质门禁变为 `SUBJECT_INVALID_SUSPENDED`）时，同事务将该商户在未结束市集上的 `ACTIVE` 期 `PUBLISHED` 状态的 `participation_publication` 置为 `WITHDRAWN`（写 `participation_publication_history` action=`CERT_INVALIDATED_WITHDRAWN` 并通知主办方管理员与商户）；同时向相关未结束市集的主办方管理员发风险提示待办。
   - **读时硬过滤**：在 `MarketCloseoutMapper.xml` `publicParticipations` 中对 `p.period_code = 'ACTIVE'` 增加 `EXISTS` 校验——要求该商户当前 `SUBJECT` 与 `QUALIFICATION` 均为 `APPROVED_VALID` 且资质 `subject_applicability_gate_code = 'CLEAR'`（`POST_EVENT` 历史客观记录按规则不受事后失效倒写）。

### 2.4 预计改动面

- **数据库迁移**：`V30__add_account_session_version_and_reconcile_revoked_tokens.sql`（给 `user_account` 加 `session_version`，并将实库 27 条无活跃角色的孤儿 `auth_refresh_token` 标为 `revoked_at=UTC_TIMESTAMP(6)`）。
- **代码文件**：`JwtService`、`JwtAuthenticationFilter`、`UserAccount`、`UserAccountMapper.xml`、`OrganizerMemberServiceImpl`、`MarketAuthorizationServiceImpl`、`MarketAuthorizationMapper.xml`、`ActivityReviewerAssignmentMapper.xml`、`TodoItemMapper.xml`、`OrganizerCertificationServiceImpl`、`FoodMarketMapper.xml`、`MerchantCertificationServiceImpl`、`MarketCloseoutMapper.xml` 及新增对应单测与隔离库 IT。

### 2.5 验收方法

1. 5 类撤权入口逐一构造端到端测试：撤成员后旧 Access/Refresh 立即 `401`、名下活动授权与审单指派 `is_current=0`、`PENDING` 待办已转派组织管理员；
2. 撤主办方认证后，旗下开放报名市集立即变 `CLOSED`、已公开市集变 `WITHDRAWN`、游客页立即返回 404；
3. 商户主体或资质失效后，其活动期已公开摊位立即变为 `WITHDRAWN` 且游客页 `1→0`，`POST_EVENT` 客观归档不受倒写。

---

## 三、现场（`onsite`）与参与公开（`participation_publication`）状态机漏洞

### 3.1 现状证据（逐条枚举未被拦截的非法迁移）

逐行通读 [OnsiteServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java) 与 [MarketCloseoutServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/closeout/impl/MarketCloseoutServiceImpl.java)，精确确认 **8 条真实存在的非法迁移漏洞**：

| 编号 | 模块与源码行号 | 未被拦截的非法状态迁移 | 实测/源码证据与业务后果 |
|---|---|---|---|
| **SM-01** | `OnsiteServiceImpl.java:141-154` (`setPolicy`)<br>`L277-287` (`check`) | **市集终态后仍可改现场策略与重写参与状态**：市集已 `FACT_ENDED`/`TERMINATED`/`CANCELED` 后仍可执行 `setPolicy` 与 `check` | 两方法均未调用 `active(market)`；`check()` 在终态后仍可能将 `allocation_status` 写回 `ASSIGNED`、`attendance_status` 从 `PAUSED_QUALIFICATION` 写回 `NOT_CHECKED`。 |
| **SM-02** | `OnsiteServiceImpl.java:364-456` (`rectify` / `submit` / `review` / `deadline` / `sendDueReminder`) | **市集结项终态（`NORMAL_COMPLETED`/`MINIMAL_ARCHIVED`）或取消后仍可新建/修改整改单** | 5 个整改写方法均未校验市集是否 `CANCELED` 或是否已进入 `market_closeout` 终态；甚至对已 `NORMAL_COMPLETED` 的市集仍可针对历史异常巡查调用 `rectify()` 插入新 `OPEN` 整改单，直接推翻结项“0 未闭环整改”冻结事实！ |
| **SM-03** | `OnsiteServiceImpl.java:402-414` (`submit`) | **`WAITING_RECHECK` 状态允许被商户无限重复提交覆盖** | L408 仅调用 `open(item)`（L694 只排除 `CLOSED`），未限定合法前驱态为 `OPEN`/`CONTINUE_RECTIFICATION`；商户在等待复查期间可反复调用 `submit` 覆盖 `latest_submission_ref` 并持续刷主办方待办/通知。 |
| **SM-04** | `OnsiteServiceImpl.java:266-273` (`release`)<br>`L291-310` (`attend`)<br>`L330-339` (`disposition`) | **三组非法现场组合态**：<br>① `release` 未检 `!site.getAttended()`，允许已签到商户被释放摊位（产生 `attended=true` + `RELEASED` 矛盾态）；<br>② `attend`/`inspect`/`disposition` 仅调 `active(market)`（L690 仅排除终态），允许在市集 **`CREATED_NOT_OPEN`（未开市）** 时直接完成 `CHECKED_IN` 签到、巡查与处置；<br>③ `attend` 在 `PAUSED_QUALIFICATION` 下允许传 `MANUAL_MISSING`/`OFFLINE_PENDING` 跳过 `guard()`（L295, L297）直接进入待核对态；`disposition` 未拦截从停业/清退态无门禁切回 `CONTINUE`。 | 源码直接缺失对应前置状态断言；其中 ② 导致未开市市集就能刷出完整签到和巡查记录。 |
| **SM-05** | `MarketCloseoutServiceImpl.java:207-213` (`decide`) | **`decide(WITHDRAW)` 无任何前置状态/阶段校验，且不重置 `merchant_confirmed`** | L207–213 `else { item.setStateCode("WITHDRAWN"); }` 对任何非 `PUBLISH` 动作无条件写 `WITHDRAWN`：① 已 `WITHDRAWN` 对象可无限次重复撤回递增版本与刷通知；② `CANCELED` 或跨期失配（`!periodMatches`）对象仍可撤回；③ 未置 `merchantConfirmed=false`（实库已实测存在 **5 条** `WITHDRAWN \| POST_EVENT \| MANUAL_CONFIRMATION \| merchant_confirmed=1`）。 |
| **SM-06** | `MarketCloseoutServiceImpl.java:154-179` (`propose`) | **`propose` 可直接把正在 `PUBLISHED` 的记录静默覆写回 `PENDING`** | L160–175 未检查 `old.getStateCode()`，当对象处于 `PUBLISHED` 时调用 `propose` 直接改写 `state_code='PENDING'` 与 `merchant_confirmed=false`，绕过正式 `WITHDRAW` 动作与下线告知。 |
| **SM-07** | `MarketCloseoutServiceImpl.java:316-384` (`batchPublish`) | **`batchPublish` 无条件覆写既有 `MANUAL_CONFIRMATION` 的 `PENDING` 或曾被主办方人工 `WITHDRAWN` 的记录** | L348–373 仅跳过字段完全相同的 `ACTIVE + PUBLISHED` 行，若 `old` 为手工确认中的 `PENDING` 或主办方刚执行过人工 `WITHDRAW`（此时报名表 consent 尚未撤回），批量发布会直接强行覆写为 `PUBLISHED + APPLICATION_CONSENT`。 |
| **SM-08** | `MarketCloseoutServiceImpl.java:388-413` (`merchantWithdraw`) | **对已跨期自动下线（`ENDED_OFFLINE`）的旧 `ACTIVE` 记录仍可执行商户撤回** | L397 仅校验 `PUBLISHED \|\| PENDING`，未校验 `periodMatches(item, market)`；市集 `FACT_ENDED` 后，历史 `ACTIVE` 记录虽已对外显示 `ENDED_OFFLINE`，仍可被反复触发撤回并写入无意义的跨期撤回记录。 |

### 3.2 风险评级

- **P1（中高危）**：状态机边界漏洞可导致已结项市集被事后篡改整改计数、已公示摊位被静默打回待确认、未开市市集提前签到，以及已撤回对象无限递增版本号。

### 3.3 修复方案（显式合法状态转移表 + 结项冻结守卫）

1. **现场履约（`OnsiteServiceImpl`）收口规则**：
   - 新增 `notClosedOut(String marketRef)` 守卫（查 `market_closeout`，若 `state_code IN ('NORMAL_COMPLETED', 'MINIMAL_ARCHIVED')` 则拒 `422 / ONSITE_NOT_ALLOWED`），在 `setPolicy`、`check`、`rectify`、`submit`、`review`、`deadline`、`sendDueReminder` 全部写入口强制调用；同时对 `setPolicy`、`check`、`rectify` 补充 `active(market)`（或对 `rectify`/`submit`/`review` 仅允许 `IN_PROGRESS` / `FACT_ENDED` 且未结项，严禁 `CANCELED`）。
   - `attend`、`confirmAttendance`、`inspect`、`disposition` 增加开市阶段校验：仅允许市集处于 `READY_TO_START`（若允许预入场）或 `IN_PROGRESS`（严禁 `CREATED_NOT_OPEN`）；对 `NO_SHOW` 要求至少已进入 `IN_PROGRESS` 且过计划结束时间。
   - `release` 增加 `allowed(!Boolean.TRUE.equals(site.getAttended()))` 拦截已到场释放摊位；`attend` 在 `PAUSED_QUALIFICATION` 下拒绝 `MANUAL_MISSING`/`OFFLINE_PENDING`（须先通过资格重检恢复）；`submit` 限定前驱态仅允许 `OPEN` 或 `CONTINUE_RECTIFICATION`（若确需补交证据可保留独立 `supplement` 或仅当 `!evidenceComplete` 时放行一次）；`rectify` 增加同一 `inspection_id` 是否已有未关闭整改单的防重校验。
2. **参与公开（`MarketCloseoutServiceImpl`）显式状态转移表**：
   - `propose`：若 `old != null`，**禁止在 `periodMatches(old, market) && "PUBLISHED".equals(old.getStateCode())` 时直接覆写**（须先显式 `WITHDRAW` 下线，再重新 `propose`）；仅允许 `old == null`、`WITHDRAWN`、同阶段 `PENDING` 修订或跨期（`!periodMatches`）新阶段提案。
   - `decide(WITHDRAW)`：强制校验 `periodMatches(item, market)` 且 `Set.of("PENDING", "PUBLISHED").contains(item.getStateCode())`（严禁对已 `WITHDRAWN` 或已 `ENDED_OFFLINE` 重复撤回），并同步执行 **`item.setMerchantConfirmed(false)`** 与 `merchantWithdraw` 保持语义一致。
   - `batchPublish`：跳过或拒绝 `old != null && "ACTIVE".equals(old.getPeriodCode()) && "MANUAL_CONFIRMATION".equals(old.getConsentSourceCode()) && Set.of("PENDING", "WITHDRAWN").contains(old.getStateCode())`，防止批量操作粗暴覆写主办方正在进行的手工确认或已人工撤回的决定。
   - `merchantWithdraw`：增加 `periodMatches(item, market)` 校验，禁止对已 `ENDED_OFFLINE` 的历史期记录再执行撤回。

### 3.4 预计改动面

- **数据库迁移**：无（或视业务需要在未来给 `onsite_rectification` 增唯一约束；本方案纯应用层即可 100% 闭环）。
- **代码文件**：
  - [OnsiteServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java) & [OnsiteMapper.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/mapper/onsite/OnsiteMapper.java) / [OnsiteMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/onsite/OnsiteMapper.xml)（新增只读查 `market_closeout` 终态与检查未闭环整改单数）。
  - [MarketCloseoutServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/closeout/impl/MarketCloseoutServiceImpl.java)。
  - 同步更新与新增单测：`OnsiteMobileWorkflowTest.java`、`PublicationConsentAndBatchTest.java`、新增 `OnsiteAndPublicationStateMachineTest.java`。

### 3.5 验收方法

1. 针对 SM-01 至 SM-08 全部 8 条非法迁移逐条编写单元测试与 HTTP 负向用例，断言全部返回 `422`（精确业务错误码）且数据库行版本与状态零变化；
2. 回归全套既有正常现场链路（分配→签到→巡查→整改→提交→复查关闭）与公开链路（单对象提案→商户确认→发布→撤回；批量预览→批量发布→取消授权下线）100% 通过。

---

## 四、独立幂等表设计（根治 7 天后永久键碰撞与并发撞键）

### 4.1 现状证据（代码 + 实库确证）

1. **代码确证 7 天碰撞陷阱**：
   - [IdempotencyGuardImpl.java:36-44](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/impl/IdempotencyGuardImpl.java#L36-L44) 调用 `auditLogMapper.selectRecentIdempotency(scope, keyHash, UTC_NOW - 7 DAYS)`（[AuditLogMapper.xml:12-18](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/audit/AuditLogMapper.xml#L12-L18)）：**只检索最近 7 天**！
   - 然而 `audit_log` 表上的唯一索引 `uq_audit_idempotency (idempotency_scope, idempotency_key_hash)` 是**永久全表唯一约束**，且 `audit_log` 作为不可覆写审计账本**永不删除历史行**！
   - **触发机制（完全真实）**：
     - **场景 1（7 天后永久碰撞）**：同一 `(scope, key)` 在 7 天后再次传入（如客户端使用业务可读键、日期重用键或重试队列延迟恢复），`selectRecentIdempotency` 因 `created_at >= cutoff` 查不到而返回 `null` → 放行执行全部业务逻辑 → 末尾 `requiredAuditService.record(...)` 执行 `INSERT INTO audit_log` → **直接撞 `ERROR 1062 Duplicate entry for key 'audit_log.uq_audit_idempotency'`**，请求崩溃为 500/503 且产生无效回滚！
     - **场景 2（高并发双发无占位锁）**：两个完全相同的请求毫秒级并发到达，双方同时执行 `selectRecentIdempotency ... FOR UPDATE` 均返回空集（MySQL 对不存在行仅加间隙锁不互斥或后插入撞唯一键），两者同时执行业务写操作，后提交方在 `INSERT audit_log` 时炸 `1062`（而非返回优雅幂等重放 `replayed=true` 或 `409003`）。
2. **实库只读证据**：
   - `audit_log` 总行数 **18,608 行**，含幂等键 **6,950 行**（占 37.3%，覆盖 5,704 个 scope、16 类业务前缀，前三位为 `ADMISSION` 2,206、`onsite` 1,313、`MARKET_COMMAND` 814）；
   - 最早一条幂等键记录时间为 **`2026-12-02 06:18:12.556257`**，截至评估日（2026-12-08）已过去 6 天多，**从 2026-12-09 06:18 起第一批历史幂等键就正式跨过 7 天线，进入永久碰撞炸雷窗口**！

### 4.2 风险评级

- **P0（高危）**：时间窗口与物理唯一约束自相矛盾，审计职责与幂等职责强耦合，次日即进入真实碰撞窗口，且高并发双发必撞 1062。

### 4.3 修复方案：新建独立 `idempotency_record` 表（`V29`）并解耦 `audit_log`

#### 4.3.1 目标表结构（`V29__create_independent_idempotency_record_table.sql`）

```sql
CREATE TABLE idempotency_record (
    idempotency_id      BIGINT       NOT NULL AUTO_INCREMENT COMMENT '内部幂等主键',
    idempotency_scope   VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '业务幂等作用域',
    idempotency_key_hash CHAR(64)    CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '原始Idempotency-Key的SHA-256十六进制',
    request_fingerprint CHAR(64)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '规范化请求语义指纹SHA-256',
    status_code         VARCHAR(16)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'IN_PROGRESS' COMMENT '状态：IN_PROGRESS / COMPLETED',
    result_resource_type VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '业务结果资源类型（供重放定位）',
    result_resource_ref VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '业务结果资源对外ref（供重放回读）',
    audit_ref           VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '关联审计引用（便于追溯）',
    created_at          DATETIME(6)  NOT NULL COMMENT '首次占位时间（UTC）',
    expires_at          DATETIME(6)  NOT NULL COMMENT '幂等窗口截止时间（默认created_at + 7 DAY）',
    completed_at        DATETIME(6)  NULL COMMENT '事务完成时间（UTC）',
    PRIMARY KEY (idempotency_id),
    UNIQUE KEY uq_idempotency_scope_key (idempotency_scope, idempotency_key_hash),
    KEY ix_idempotency_expires (expires_at),
    CONSTRAINT ck_idempotency_key_hash CHECK (REGEXP_LIKE(idempotency_key_hash, '^[0-9a-f]{64}$')),
    CONSTRAINT ck_idempotency_fingerprint CHECK (REGEXP_LIKE(request_fingerprint, '^[0-9a-f]{64}$')),
    CONSTRAINT ck_idempotency_status CHECK (status_code IN ('IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT ck_idempotency_window CHECK (created_at < expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='独立请求幂等控制表（与不可覆写审计日志解耦）';
```

- **同期解除 `audit_log` 永久唯一约束**：
  - 将 `audit_log` 中最近 7 天内（`created_at >= UTC_TIMESTAMP(6) - INTERVAL 7 DAY`）的非空幂等记录全量回填至 `idempotency_record`（`status_code='COMPLETED'`，`expires_at = created_at + INTERVAL 7 DAY`），实现无缝零中断切换；
  - 将 `audit_log` 的 `UNIQUE KEY uq_audit_idempotency (idempotency_scope, idempotency_key_hash)` **降级为普通查询索引** `ix_audit_idempotency (idempotency_scope, idempotency_key_hash)`（保留审计留痕列与历史值，但彻底解除 `audit_log` 上的永久唯一碰撞！）。

#### 4.3.2 并发占位与过期清理策略

1. **防并发双发协议（`IdempotencyGuardImpl.begin`）**：
   - 使用 **`INSERT IGNORE INTO idempotency_record (..., status_code='IN_PROGRESS', ...)`** 原子占位：
     - **插入影响 1 行**：获得本 `(scope, keyHash)` 唯一执行权，继续执行业务逻辑；在同事务末尾写入审计后调用 `complete(decision, resourceType, resourceRef, auditRef)` 更新为 `COMPLETED`（若业务异常回滚，该占位行随同事务自动回滚，不残留脏 `IN_PROGRESS`！）。
     - **插入影响 0 行（键已存在）**：执行 `SELECT ... FROM idempotency_record WHERE idempotency_scope=? AND idempotency_key_hash=? FOR UPDATE`（阻塞等待并发中的前者提交或回滚）：
       - 若已过 `expires_at <= now`：先原子更新刷新该行（重置 `request_fingerprint`、`status_code='IN_PROGRESS'`、`created_at=now`、`expires_at=now+7d`、`result_resource_*=NULL`），将其视为**合法过期后新请求**重新执行——**彻底消灭 7 天后永久碰撞！**
       - 若未过期且指纹不等：立即抛 `409 / IDEMPOTENCY_KEY_CONFLICT`（`409003`）；
       - 若未过期且指纹一致且 `COMPLETED`：返回 `Decision(..., replayed=true, previousRecord)` 供上层按 `resultResourceRef` 无副作用重放！
2. **定期清理策略**：
   - 开启轻量 Spring `@Scheduled`（如每日 UTC 03:00，单批 `DELETE FROM idempotency_record WHERE expires_at < UTC_TIMESTAMP(6) - INTERVAL 1 DAY LIMIT 2000` 循环至清空，利用 `ix_idempotency_expires` 走索引不锁表），保持 `idempotency_record` 体积常年精简；同时因为上述“遇过期行原位覆写刷新”机制，即使清理任务延迟也不影响 7 天后键复用。

### 4.4 预计改动面

- **数据库迁移**：`V29__create_independent_idempotency_record_table.sql`（新建 `idempotency_record`、回填近 7 天 6,950 条记录、将 `audit_log.uq_audit_idempotency` 降级为普通索引 `ix_audit_idempotency`）。
- **代码文件**：
  - 新增 `IdempotencyRecord.java`、`IdempotencyRecordMapper.java`、`IdempotencyRecordMapper.xml`、`IdempotencyCleanupJob.java`。
  - 改造 `IdempotencyGuard.java`（`Decision.previous()` 兼容只读摘要记录或补充 `complete(...)` 回调，尽量保持全部 16 处调用方最小改动——可在 `RequiredAuditServiceImpl.record(AuditEvent)` 内自动检测 `event.idempotencyScope() != null` 时同步调用 `idempotencyRecordMapper.markCompleted(...)`，**调用方 0 处需额外改写！**）。
  - 改造 [IdempotencyGuardImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/impl/IdempotencyGuardImpl.java)、[RequiredAuditServiceImpl.java](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/java/com/zcx/service/audit/impl/RequiredAuditServiceImpl.java)、[AuditLogMapper.xml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/mapper/audit/AuditLogMapper.xml)。
  - 同步更新 `IdempotencyGuardTest.java` 及新增并发双发与 7 天过期复用测试。

### 4.5 验收方法

1. 迁移后对账：`idempotency_record` 完整回填近 7 天记录、`audit_log` 行数 0 减少且 `uq_audit_idempotency` 已转为普通索引；
2. 7 天过期复用实测：在测试库将一条 `idempotency_record.expires_at` 调至过去时间后，用同 `(scope, key)` 发不同参数与相同参数新请求，均成功执行返回 `200/201` 且在 `audit_log` 正常新增审计行（0 处 `ERROR 1062`）；
3. 并发双发实测：双线程用相同 `(scope, key)` 同毫秒发起写请求，1 条真实写入、1 条优雅重放（或不同参数 409），0 处 500/1062。

---

## 五、演示库与测试库完全隔离 + 空库 `V1→V28` 重放演练

### 5.1 现状证据（清表风险与未验证边界）

1. **清表 `*IT` 裸连开发/演示库现状**：
   - [infra/docker/compose.yaml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/infra/docker/compose.yaml) 仅创建单一数据库 `food_market_platform`；
   - [application-local.yaml](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/main/resources/application-local.yaml) 直接绑定 `${APP_DB_URL}`；
   - **全部 11 个 `*IT.java`**（`Slice0FullStackMySqlIT`、`Slice2/3/4/5RuntimeMySqlIT`、`Slice0MapperIT`、`Slice2MySqlIT`、`IdentityMapperIT`、`OrganizerCertificationCaseIT`、`MySqlConnectionIT`、`S3CompatibleObjectStoreIT`）均硬编码 `@ActiveProfiles("local")`，且 **`backend/pom.xml` 未配置 `maven-failsafe-plugin` 与独立 `test` 数据源**；
   - 危险操作清单：
     - [Slice0FullStackMySqlIT.java:148-157](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/api/Slice0FullStackMySqlIT.java#L148-L157)：直接对 `APP_DB_URL` 执行 `SET FOREIGN_KEY_CHECKS=0; TRUNCATE TABLE ...`，**无任何数据库名校验**，一旦环境变量指向演示库即瞬间清空全库；
     - [S3CompatibleObjectStoreIT.java:357-362](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/service/objectstorage/S3CompatibleObjectStoreIT.java#L357-L362) 与 [Slice2RuntimeMySqlIT.java:983](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/api/Slice2RuntimeMySqlIT.java#L983)：直接执行 `DELETE FROM`；
     - [OrganizerCertificationCaseIT.java:218-223](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/backend/src/test/java/com/zcx/mapper/organization/OrganizerCertificationCaseIT.java#L218-L223)：直接在目标库 `CREATE TRIGGER ... BEFORE INSERT ON audit_log`，异常中断会阻塞全站写入；
     - `frontend/tests/live-*.test.js`：通过 `docker exec` 直连 `MYSQL_DATABASE`（演示库）灌入种子数据，历史上累计向演示库污染了 **4,223 个 IT 账号**。
2. **空库 `V1→V28` 重放静态风险初查**：
   - 已对 `V1`–`V28` 全部 28 份迁移脚本做了静态扫描，需在实机空库重点验证 4 个脚本：
     - `V14`（`PREPARE`/`EXECUTE` 动态加列）、`V21`（空表 `DROP CHECK`）、`V26`（`SET @qual_offset = COALESCE(MAX(...), 0)` 与 4 表→2 表）、`V28`（9 张空表 `DROP PRIMARY KEY, ADD COLUMN ... AUTO_INCREMENT PRIMARY KEY FIRST` 及全部外键重建顺序）。
   - T151 与 T152 审查均明确记录“未在空库实机重放 `V1→V28`”为未验证边界。

### 5.2 风险评级

- **P0（基础设施前置高危）**：既存在误跑 `*IT` 一键清空演示/验收库的灾难风险，又导致所有 `*IT` 长期不敢运行，使后续地基加固缺乏真实 MySQL 集成测试回归网。

### 5.3 修复方案

#### 5.3.1 演示/验收库与测试库完全隔离（零新增容器，同实例双 Schema + 硬防呆守卫）

1. **数据库层双 Schema 隔离（复用现有 `food-market-platform-dev-mysql-1`，不增新容器）**：
   - 演示/验收库保持 `food_market_platform` 不动（专供在线后端与人工验收使用）；
   - 初始化独立测试 Schema `food_market_platform_test`（授权专用测试账号或 `food_market_app` 仅在显式配置测试 URL 时访问），Redis 使用独立 DB 编号（如 `spring.data.redis.database=1`，开发库用 `0`），MinIO 使用独立测试前缀或独立 bucket `food-market-platform-test`。
2. **Spring 测试配置与硬防呆守卫（双重防误连）**：
   - 新增 `backend/src/test/resources/application-it.yaml`：显式绑定 `${APP_TEST_DB_URL}`（默认指向 `jdbc:mysql://127.0.0.1:13306/food_market_platform_test?...`，绝不读取 `APP_DB_URL`！）、`spring.data.redis.database: 1`、`spring.flyway.enabled: true`（测试库自动执行 Flyway 校验与迁移）。
   - 新增公共测试基类/守卫 `IsolatedTestDatabaseGuard`：任何会执行 `TRUNCATE`、`DELETE`、`CREATE TRIGGER` 或造数清理的 `*IT` 在 `@BeforeAll` 必须调用 `IsolatedTestDatabaseGuard.assertSafeTestSchema(dataSource)`——实时读取 `SELECT DATABASE()`，**强制断言库名必须以 `_test` 结尾（如 `food_market_platform_test`）且绝不等于 `food_market_platform`**，否则立即抛出 `IllegalStateException` 硬中止！
   - 将全部 11 个 `*IT.java` 由 `@ActiveProfiles("local")` 切换为 `@ActiveProfiles("it")`（并将 `Slice0FullStackMySqlIT`、`OrganizerCertificationCaseIT` 中直读 `APP_DB_URL` 的 `DriverManagerDataSource` 全部改为读取 `APP_TEST_DB_URL` 并先过白名单守卫）。
   - `backend/pom.xml` 配置 `maven-failsafe-plugin` 规范分离 `mvn test`（纯无状态单测）与 `mvn verify -Pit`（仅当显式开启 `it` profile 时才运行隔离库 `*IT`）。
   - `frontend/tests/live-*.test.js`：增加库名守卫环境变量 `LIVE_TARGET_DB`（仅在显式授权目标库时才允许灌入测试种子）。

#### 5.3.2 全新空库 `V1→V28`（及后续 `V29`/`V30`）重放演练方案

1. **演练前置**：在同一 MySQL 实例中创建干净空库 `food_market_platform_test`（`CREATE DATABASE IF NOT EXISTS food_market_platform_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`；若已有旧演练数据先 `DROP DATABASE` 重建干净空库，**严禁触碰 `food_market_platform`**）。
2. **全量重放**：通过 Flyway 11.7.2 对 `food_market_platform_test` 从零执行 `migrate`（`V1` → `V28`）并立即执行二次 `validate`（断言 `CURRENT=28, PENDING=0, ERROR_COUNT=0`）。
3. **结构等价比对（核心门禁）**：运行只读比对脚本，将 `food_market_platform_test` 与当前演示库 `food_market_platform` 的 `information_schema` 元数据逐项比对：
   - 基础表清单与数量（53 张）100% 一致；
   - 全部 652 列名称、类型、可空性、默认值、生成列表达式 100% 一致；
   - 索引（273）、外键（126）、CHECK 约束（172，全部 `ENFORCED=YES`）100% 一致（若发现任意历史演进漂移如索引名或约束名差异，单列登记并决定是否补齐前向迁移对齐）。
4. **验证清表 `*IT` 在隔离库全绿**：对重放完成的 `food_market_platform_test` 执行全部非 MinIO `*IT`（验证防呆守卫放行、测试全通，且演示库 `food_market_platform` 行数与 `audit_log` MAX ID 纹丝不动！）。

### 5.4 预计改动面

- **数据库迁移**：无生产库迁移；新增测试库初始化与空库重放演练脚本（如 `infra/docker/init-test-db.ps1` 或 Maven profile 配置，按最小原则落地）。
- **代码文件**：
  - `backend/pom.xml`（补充 `maven-failsafe-plugin` 与 `it` profile）。
  - `backend/src/test/resources/application-it.yaml`（新文件）。
  - `backend/src/test/java/com/zcx/support/IsolatedTestDatabaseGuard.java`（新文件）。
  - 11 个 `*IT.java`（切换 `@ActiveProfiles("it")`、接入 `IsolatedTestDatabaseGuard`、替换直读 `APP_DB_URL` 为 `APP_TEST_DB_URL`）。

### 5.5 验收方法

1. **防呆守卫负向实测**：故意将 `APP_TEST_DB_URL` 指向 `food_market_platform` 跑 `Slice0FullStackMySqlIT`，必须立刻触发 `IsolatedTestDatabaseGuard` 拒绝启动，演示库 0 表被 `TRUNCATE`；
2. **空库重放 `V1→V28` 实测**：在 `food_market_platform_test` 从零迁移至 `V28`，`validate` 0 错误，且与 `food_market_platform` 的 53 表 / 652 列 / 273 索引 / 126 外键 / 172 CHECK 比对差异清晰归零（或逐项登记）；
3. **隔离库全量 `*IT` 验证**：在 `food_market_platform_test` 实机跑通核心 `*IT`，前后比对演示库 `food_market_platform` 行数与关键摘要 100% 零变化。

---

## 六、后续执行任务拆分建议与逐项推荐推理档位

> 依据风险紧急度、模块依赖拓扑与测试验证前置关系，建议将五项地基加固拆分为 **4 个串行执行包**（每包沿用“执行 + 独立审查”两步闭环）。**必须先执行包 1**，以便后续包 2/3/4 可直接在隔离测试库上跑通真实 MySQL 并发/幂等/级联/状态机集成测试。

| 执行顺序与任务包 | 涵盖地基项 | 打包理由与先后依赖 | 执行任务推荐档位 & 一句理由 | 审查任务推荐档位 & 一句理由 |
|---|---|---|---|---|
| **包 1（P0 基础设施先行）**<br>演示/测试库隔离与空库 `V1→V28` 重放 | **第（5）项** | 解除 `*IT` 清表误伤演示库的红线，补齐 T151/T152 遗留的空库重放未验证边界，为包 2/3/4 提供安全真实的 MySQL 集成测试跑道。 | **`medium`** — 改动集中于 Spring `it` profile、清表白名单守卫、`pom.xml` failsafe 配置与空库重放演练，路径明确且不触碰核心业务状态机。 | **`medium`** — 核验点清晰标准（守卫负向拦截、空库 `V1→V28` 与开发库元数据 0 差异、演示库零扰动）。 |
| **包 2（P0 并发与幂等底座）**<br>AB-BA 死锁修复 + 独立幂等表（`V29`） | **第（1）项 + 第（4）项** | 均为 P0 级高危事务与并发底座（且实库最早幂等键次日即满 7 天碰撞线），同处认证/审计核心写事务入口，合并打包可一次完成并发与幂等压测验收。 | **`high`** — 涉及统一 `merchant→S→Q` 锁序改造、外层有界死锁重试，以及全站 16 类幂等 scope 从 `audit_log` 无损迁移至 `V29` `idempotency_record` 的跨模块重构。 | **`high`** — 须独立复核双线程并发死锁消除实测、7 天过期键复用与并发双发幂等竞争，以及 `audit_log` 6,950 条幂等记录迁移对账。 |
| **包 3（P1 核心状态机收口）**<br>现场履约与参与公开状态机漏洞修复 | **第（3）项** | 集中于 `OnsiteServiceImpl` 与 `MarketCloseoutServiceImpl` 两处状态机，先将 `participation_publication` 撤回语义与 `merchant_confirmed` 重置规范到位，再支撑包 4 的撤权级联下线。 | **`high`** — 需同时对齐市集三轴状态、结项冻结终态、现场签到/整改与手工/批量公开 8 条迁移边界，确保精准拦截非法跳转且不误伤既有正向上下游流程。 | **`medium`** — 按本方案枚举的 SM-01 至 SM-08 逐条做负向用例与既有链路回归核对即可，验收口径明确量化。 |
| **包 4（P1 权限安全闭环）**<br>全链路撤权级联联动加固（含 `V30`） | **第（2）项** | 依赖包 3 规范后的公开撤回语义；横跨会话鉴权、组织成员、活动授权、审单指派、主办方/商户双认证、市集公开与待办通知全链路，并需稳妥收敛实库 27 条孤儿会话与 10 条失效组织市集。 | **`xhigh`** — 横跨 Slice 0–5 全部核心域、新增 JWT 会话版本即时吊销机制并编排多表事务级联与历史脏数据收敛，全局耦合度与边界风险最高。 | **`high`** — 须覆盖 5 类撤权入口逐一实测会话立拒 `401`、待办转派、公开下线与只读边界，严防漏级联或过度误伤。 |

---

## 七、与 `docs/01-产品需求与业务规则.md` 边界说明

- 本步未修改 [docs/01-产品需求与业务规则.md](file:///D:/Users/22364/Desktop/学习（简单基础二轮）/项目相关/阶段项目/docs/01-产品需求与业务规则.md) 原文。
- 上述五项加固全部属于**底层工程可靠性与业务规则显式化补强**（防止死锁、落实撤权生效、封堵未拦截的非法跳转、解决 7 天幂等键碰撞、隔离测试库），与 `docs/01` 冻结规则无冲突；其中包 4 若涉及对实库历史 10 条“非有效主办方仍开放/公开市集”做存量状态收敛，建议在包 4 执行前向用户确认是否一并收敛历史存量还是仅约束新增撤权事件（**先单列待定夺，不擅自替用户拍板**）。
