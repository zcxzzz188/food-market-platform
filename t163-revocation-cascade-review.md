# T163 第 2 步：撤权级联对抗性审查

日期：2026-12-11（Asia/Shanghai）。

**审查结论：不通过，须先修复 4 项已复现缺陷（2 项 P1、2 项 P2）。包 4 不关闭。**

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。任务派发要求 max，不将派发值当作运行端证明。

本次审查确认了第 1 步会话失效、授权/指派结束及主要事务机制，也发现其“责任交接、读过滤及幂等全部 PASS”的结论覆盖不足。既有回归实跑通过；新增 6 个反例全部复现错误，归并为下述 4 项缺陷。仅交付审查报告及追加留档，未修业务代码。

## 一、提示词要求的

### 1. 审查范围与方法

以 T162 修正和本轮用户要求为准，核查第 1 步报告、当前撤权调用链、Mapper SQL、通知/待办所属域命令、正式 DEC 和真实测试结果。重点追踪了登录/刷新/撤销的事务顺序，成员/授权/指派互斥，责任承接、提交后通知，以及 ACTIVE/POST_EVENT 公开边界。

审查开始于 **17:45:56 +08:00**，记录 HEAD `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`、381 个 `backend/src` 文件哈希、原执行报告哈希及日志前缀：[审查输入](backend/target/t163-review-input.json)。审查结束复核源码 **381/381 未变**，原执行报告未变。原有 dirty/untracked 内容未恢复、清理或归入本轮修改。第 1 步只有源码哈希清单，没有完整旧源码，不能由此生成逐行前后 diff，也不将它扩大为工作区全部文件的增量证明。

实测复用既有 `it` profile、随机端口 Java HTTP、`food_market_platform_test`、Redis DB 1 及 `food-market-platform-test` bucket。启动前检查测试库，清表前另检查精确库名；新增探针同样逐夹具断言 `SELECT DATABASE()='food_market_platform_test'`。开发库仅以 CLI 显式只读事务取证，没有通过 Spring/Flyway 连接。未新建库、工程、依赖、分支、备份、沙箱或隔离环境，未部署服务或重启已有容器。

### 2. 必须修复的发现

#### T163-R-01 / P1 / OWNED_DEFECT：生产报名通知漏过责任交接

**问题。** 撤成员或撤单场审单授权成功后，生产流程生成的待跟进通知仍由原工作人员负责。

**代码证据。** [RevocationCascadeMapper.xml](backend/src/main/resources/mapper/identity/RevocationCascadeMapper.xml) L62–74 强制按通知自身的 `organizer_id/market_id` 筛选；审单范围的类型清单也没有 `TODO_REVIEW_REMINDER`。但 [ActivityAdmissionServiceImpl.java](backend/src/main/java/com/zcx/service/admission/impl/ActivityAdmissionServiceImpl.java) L828–831 生成的真实 `ACTIVITY_ADMISSION` 决定通知将这两个字段留空；L815–821 生成的待审提醒类型正是 `TODO_REVIEW_REMINDER`。因此前者在成员和单场授权撤销时均漏选，后者在单场审单授权撤销时漏选。

**实测。** 使用真实 HTTP 报名/参加决定生成通知，没有手工补齐通知范围，也没有 SQL 制造 PENDING：测试配置下邮件不可投递，由正式通知服务产生 PENDING。随后正式撤权 API 返回 200，但三条通知的 owner、版本和 PENDING 均原样保留：

| 反例 | 应承接管理员 → 实际 owner | 请求 ID | 原始证据 |
|---|---|---|---|
| 撤成员后的真实 `ACTIVITY_ADMISSION` | 1 → 3（原工作人员） | `req_9d29bc873c56631f009ced448538be8a` | `t163-review-probes.log` L73 |
| 撤审单授权后的真实 `ACTIVITY_ADMISSION` | 33 → 35（原工作人员） | `req_d948cfd0978fbd6cf05916d163ca3a11` | 同日志 L77 |
| 撤审单授权后的真实 `TODO_REVIEW_REMINDER` | 41 → 43（原工作人员） | `req_7eac0d92ea034d4b24d497da06927dbf` | 同日志 L78 |

编号是隔离测试库虚构账号 ID。收件人保持不变的断言通过，失败的是责任承接断言。

**影响。** 跟进责任仍挂在已撤权人员名下，不能满足责任交接验收。对范围字段为空且原 owner 已退组的决定通知，现有通知管理 SQL 又通过 owner 的当前成员关系识别组织，进一步造成组织管理员无法按该关系接管。

**最小修复方向。** 按真实业务来源解析通知的组织、场次及责任范围，覆盖正式产生的提醒类型，再通过通知所属域转移 owner。不能只给 SQL 加一个空范围例外：`RevocationCascadeService.transfer` 当前还按通知的空 `organizer_id` 选择承接人，这会误选平台管理员。须使用解析后的业务归属，同时保持原收件人、触达/跟进事实和其它场次/事项范围。

**原专项漏检原因。** [RevocationCascadeMySqlIT.java](backend/src/test/java/com/zcx/api/RevocationCascadeMySqlIT.java) L224–227 手工创建的 `ACTIVITY_ADMISSION` 填入了组织和市集字段，并用 SQL 设为 PENDING，与生产决定通知的实际形状不同。其通过不能证明生产通知交接通过。

#### T163-R-02 / P1 / OWNED_DEFECT：提交后迟到通知重新写入已撤权 owner

**问题。** 即使补齐 R-01 的筛选，撤权事务只交接扫描时已经存在的通知，仍遗漏原业务提交后、撤权提交后才创建的通知。

**代码证据。** [RevocationCascadeService.java](backend/src/main/java/com/zcx/service/identity/RevocationCascadeService.java) L161–166 仅扫描当时已有的 PENDING；[PostCommitSupportServiceImpl.java](backend/src/main/java/com/zcx/service/notice/impl/PostCommitSupportServiceImpl.java) L39–54 在原业务提交后创建通知；[NoticeServiceImpl.java](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java) L287–308 直接采用原命令携带的 owner，没有在创建时重查撤权后的责任归属，也没有与撤权共用责任变更互斥边界。

**确定性交错。** 新探针只用 `NoticeService` 的 spy 和 CountDownLatch 延迟一次正式通知原方法，仍执行真实业务、HTTP 和 MySQL，没有替换业务结果：

1. 真实参加决定提交；另一数据库连接查到当前决定已经存在。
2. 原决定通知尚未插入，查询结果为 0。
3. 正式 HTTP 撤成员返回 200，独立查询确认当前成员关系已结束。
4. 放行原通知方法，真实通知落库为 `PENDING / owner=27`，应承接管理员为 25，收件人仍为商户 29。

证据：[原始日志](backend/target/t163-review-probes.log) L76；撤权请求 ID `req_17a384b6411e43c00c26da133804bfaf`；测试 `reviewPostCommitDeliveryCannotInstallARevokedFollowupOwner`。该交错不是 22 次 MySQL 等待之一，未将 latch 调度冒充数据库锁证据。

**影响与修复方向。** 成功撤权后可以再次出现无人合法承接的跟进责任。应在通知所属域落库时解析并校验当前责任，且让责任判定与写入同撤权互斥；保留提交后独立事务及通知失败不回滚原业务的规则。不能靠扩大现有扫描、延时重试、历史补扫或把通知搬回主事务解决。

#### T163-R-03 / P2 / OWNED_DEFECT：新公开过滤排除了已取消市集的最小历史摘要

**问题。** 原本已 PUBLISHED 的市集经合法取消后，公开详情返回 404；列表也使用同一筛选，排除该历史对象。

**代码证据。** [FoodMarketMapper.xml](backend/src/main/resources/mapper/market/FoodMarketMapper.xml) L64–74 的历史分支只允许 `FACT_ENDED/TERMINATED`，活动分支只允许 `CREATED_NOT_OPEN/WAITING_TO_START/STARTED`，没有 `CANCELED`。这与 [docs/01](docs/01-产品需求与业务规则.md) L130 已记录的 `FACT_ENDED/TERMINATED/CANCELED` 最小历史摘要规则，以及 [MarketLifecycleServiceImpl.java](backend/src/main/java/com/zcx/service/market/impl/MarketLifecycleServiceImpl.java) L722–727 的历史投影实现不一致。

**实测。** 未开市夹具经真实发布 API → 游客详情 200 → 正式取消 API 200；数据库保留 `CANCELED / OPEN / PUBLISHED / version=2`，随后游客详情 **404 / 404001**。证据：[原始日志](backend/target/t163-review-probes.log) L75，请求 ID `req_745c5fdd1467a01e92f000ff2dd5eb4b`。没有用 SQL 强行把已开市活动改成取消。

**影响与最小修复方向。** 读时过滤额外隐藏了既有历史摘要，不能判定公开边界回归无损。将已取消对象纳入原已公开市集的历史分支，继续返回 `venueSummary=null` 的最小字段；保持未公开/已撤回对象不展示，取消活动的商户与摊位仍不恢复公开。

#### T163-R-04 / P2 / OWNED_DEFECT：目标账号停用后，同键授权撤销无法重放

**问题。** 单场授权已经成功撤销，随后平台停用目标账号，再重放原先成功的同键请求，会从 200 变为 404。

**代码证据。** [MarketAuthorizationServiceImpl.java](backend/src/main/java/com/zcx/service/market/impl/MarketAuthorizationServiceImpl.java) L170–187 在调用 `IdempotencyGuard.begin` 之前先调用 `lockMember`；[RevocationCascadeService.java](backend/src/main/java/com/zcx/service/identity/RevocationCascadeService.java) L101–107 对目标账号非 ACTIVE 直接返回 404，因此永远到不了已成功请求的重放分支。

**实测。** 正式授权撤销 200 → 测试桥调用受控停用服务 200 → 原管理员、原路径、原请求体、原 Idempotency-Key 再次撤销：**404 / 404001**。审计没有重复新增，但 HTTP 成功结果无法重放。证据：[原始日志](backend/target/t163-review-probes.log) L74，请求 ID `req_3fb65725c282908b27e3b932d4a0fd19`。

**影响与最小修复方向。** 已成功操作的重试受到后续目标状态变化影响，幂等验收不能无保留 PASS。保留当前调用人权限和目标租户/场次校验，在成功重放识别之后再对新请求执行目标账号可用性校验；不得为重放放宽调用人的现行权限。

### 3. 已确认的机制与规则边界

- **会话机制成立。** 复用 MySQL Refresh family；登录、刷新、登出及失败后的 family 撤销均先取账号锁再操作 token。账号撤角色/停用和撤成员在成功事务内撤销活跃 Refresh，JWT 过滤器据账号状态及活跃 family 拒绝旧 Access。没有新增 sv/session_version 或改变旧 JWT claim 格式，未引入部署时集中登出。单场授权撤销保留会话，组织/商户认证失效仍能登录。
- **授权关系互斥有效。** 新增/撤销成员、邀请接受、授权新增和指派新增共用固定角色行锁；父行按市集、组织顺序取得，再到账号及关系行。成员撤销与授权/指派新增双向交错通过。固定角色行会串行化权限变更，未作容量结论。
- **停用外键交错与 NOWAIT 行为成立。** 先持账号 S 完成交接、阻止并发签发，最后 NOWAIT 升级为 X；冲突返回 409001，整笔事实、责任、令牌和审计回滚。原专项实际复跑通过，没有用有限重试冒充锁序修复。
- **所属域与事务基本正确。** 指派结束、待办 TRANSFERRED/承接创建、通知 owner 更新分别通过所属域 MANDATORY 命令。必要审计故障回滚、通知创建故障不回滚业务的原专项复跑通过；这不覆盖 R-01/R-02 的通知选取及迟到写入缺口。
- **活动期认证过滤主要成立。** 组织当前效力/起止期限，商户双认证/期限、资格门禁、申请及失效游标过滤，以及认证恢复不自动复活旧展示的现有用例通过。FACT_ENDED/POST_EVENT 历史保留通过。参与公开 Service 先检查市集公开边界，再执行参与公开 SQL；不能仅凭 SQL 没直接 JOIN 组织就认定端点绕过了组织过滤。取消历史例外见 R-03。
- **自动处理范围受控。** 未发现本包新增统一 STOPPED/WITHDRAWN、自动撤参加决定、释放摊位、停止经营、历史修复 UPDATE、生产管理 API、迁移或新依赖。状态码沿用 STOPPED、WAITING_TO_START、STARTED；READY_TO_START 是命令。T153 与 DEC 冲突的自动处理仍不实施；新增管理 API、逐场风险提示/历史补扫等仍待规则定夺，不记为已完成。

锁序结论限于所追踪调用链和实际交错，没有观察到新的反向等待；22 次有限构造不能证明全系统任意交错或生产负载下永无死锁。

### 4. 实际测试结果与可复核证据

本次重新运行了执行方验收命令，没有只引用其通过摘要。

| 验证集 | 本次审查实跑结果 |
|---|---|
| 后端安全/单元/契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| 原撤权专项 `RevocationCascadeMySqlIT#cascade*` | **17/17**，0 失败、0 错误、0 跳过 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过**，0 失败、0 错误 |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| 原相关 IT 合计 | **83 项：82 通过、0 失败、0 错误、1 跳过**；即 17 专项 + 65 其它必测通过 |
| 新增审查反例 `T163ReviewMySqlIT#review*` | **6 项：6 失败、0 错误、0 跳过**；对应 R-01 的三种实际通知、R-02 的提交后交错、R-03、R-04各一项 |

原回归于 **17:53:34 BUILD SUCCESS**，日志 [t163-review-regression.log](backend/target/t163-review-regression.log)。实际复现原有 **22 次 MySQL 等待**：user_account 12、business_role 4、organizer 2、merchant 2、food_market 1、todo_item 1。用例通过 `performance_schema.data_lock_waits` 确认等待后才释放先行事务，覆盖撤权与登录/刷新、授权/指派、组织/商户公开发布，以及现场/待办在途事实。只统计原专项输出，未把新增 latch 调度计入。

新增反例的 [原始日志](backend/target/t163-review-probes.log) L73–78 留存六条请求及前后快照，L79/L223 为 6 项失败统计，L228 为 BUILD FAILURE。对应 XML 为 `backend/target/failsafe-reports/TEST-com.zcx.api.T163ReviewMySqlIT.xml`。这些是明确业务断言失败，不是环境错误；未改业务实现或放宽预期使其变绿。

全部当前 XML 的套件数、逐项结果、跳过名称、哈希、失败消息、请求证据和源码/开发库比对，见 [结构化证据](backend/target/t163-review-evidence.json)。采集器按本次命令开始时间检查 XML 新鲜度，并按既定 47 个安全套件和 6 个 IT 名称分组，未混入其它旧 IT。新增 6 项另计，不混入原 17/65。

实际命令（PowerShell，使用既有环境入口，凭据未写入报告）：

```powershell
. ./backend/target/t160-test-env.ps1
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify

# 用既有 Failsafe XML 中的 java.class.path 编译 target 内探针
javac -proc:none -encoding UTF-8 -cp <已有测试类路径> -d backend/target/test-classes backend/target/T163ReviewMySqlIT.java
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=T163ReviewMySqlIT#review*' failsafe:integration-test failsafe:verify
```

Maven 通过执行端权限升级机制写既有 `.m2` 锁文件，无自动审批拒绝遗留。首次辅助 XML 汇总命令退出码为 1、未生成汇总文件，原因未从该次空输出确认；随后使用 target 内 Python 标准库采集器完成，不计作测试失败或通过。原执行方前序失败日志及本次六项失败均保留。

### 5. 开发库只读与历史登记

前态 [t163-review-dev-before.json](backend/target/t163-review-dev-before.json)，后态 [t163-review-dev-after.json](backend/target/t163-review-dev-after.json)，元数据 [t163-review-dev-metadata.json](backend/target/t163-review-dev-metadata.json)。

- 取证窗口：**17:46:01.6431409 → 17:57:36.6572503 +08:00**；前态在本次测试前取得，没有事后重建。
- MySQL CLI 显式只读一致性事务，实际 `@@transaction_read_only=1`，开发库版本 8.4.11。**53 张业务表、653 列，逐表行数及全字段逐行摘要 53/53 相同**。
- 前后总 SHA-256 均为 **C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B**，亦与第 1 步记录相同。摘要采用已有 SQL 行哈希算法，不将新算法冒充旧前态。
- 数值 Flyway 版本核实为 **V29**；含台账 **54 表、663 列**；无 session_version。沿用摘要文件中字符串 MAX(version)=9 的原始记录，另用数值 MAX 核实 29，没有改写旧证据。
- 无有效角色且 Refresh 未撤销未过期的账号当前 **0**。失效组织相关市集 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED。只登记，未修复。
- 五行 `WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7` 历史异常引用及摘要均未变：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

结论限于该窗口前后业务数据无可观察变化；不声称摘要能排除外部修改后完全还原的瞬时变化。没有对历史数据补跑撤权或执行开发库业务 UPDATE。

### 6. 验收逐项核对

| 验收项 | 审查结论 |
|---|---|
| 成员撤销 | **部分通过 / 不满足完整级联验收**：授权、指派、待办、令牌主链通过；真实报名通知漏交接，且有提交后迟到写入，R-01/R-02。 |
| 单场授权撤销 | **部分通过 / 不满足完整级联验收**：对应指派结束、其它场/范围/会话保留；两类正式通知漏交接，R-01；后续停用破坏同键重放，R-04。 |
| 组织认证失效 | 当前认证事实、活动期过滤、会话保留及不改市集三轴的现有用例 **PASS**；公开过滤整体仍受 R-03 阻断。 |
| 商户认证变化 | 主体/资质两入口、活动期过滤、资格依赖及保留登录的现有用例 **PASS**；恢复测试包含明确 SQL 夹具，不冒充完整真实再认证全链路。 |
| 账号角色撤销/停用 | 受控服务钩子、权限、会话失效、必要责任处理及 NOWAIT 原子回滚的现有用例 **PASS**；无新增生产管理 API，HTTP 通过测试 profile 桥接。 |
| 旧 Access/Refresh 即时失效 | **PASS（成功事务提交边界）**；登录/刷新双向交错及旧令牌拒绝实测成立。 |
| 锁顺序 | 本包追踪和原 22 次等待交错 **PASS（有限范围）**；未观察新反向等待，未证明任意全系统交错或容量。 |
| 责任/审计原子性及通知规则 | 已选中的待办/责任更新、必要审计回滚及通知失败不回滚主事实 **PASS**；通知责任选取和迟到创建 **FAIL**，R-01/R-02。 |
| 读时硬过滤、ACTIVE/POST_EVENT 与 DEC | 主过滤和已测恢复/活动后边界 **PASS**；取消历史摘要 **FAIL**，R-03，不能整体判定回归无损。 |
| 重复调用、跨组织隔离、恢复不复活 | 原专项的即时重放、组织/场次隔离、成员重授与认证恢复用例 **PASS**；后续停用后的成功请求重放 **FAIL**，R-04。 |
| 历史数据零变化 | **PASS**：本次窗口 53/53 表摘要一致、五行异常未动，0/20 只登记。 |
| 安全测试和相关 IT 回归 | 原必测范围 **PASS**：149 安全 + 17 专项 + 65 其它 IT；1 外部 AI 明确跳过。新增审查反例 **6/6 失败**，整包验收不通过。 |
| 报告与留档 | 本报告已生成；`remediation-log.md` 末尾纯追加 T163 第 2 步执行验证结果与审查意见，旧前缀验签见 [t163-review-append-verification.json](backend/target/t163-review-append-verification.json)。 |
| 包 4 关闭 | **不关闭**。须先修复并复测 R-01～R-04；本次始终为 GPT 非独立审查。 |

## 二、agent 自己加的

没有新增产品功能、正式测试源码或业务修复。为完成对抗性审查，在既有 `backend/target` 内添加了 [T163ReviewMySqlIT.java](backend/target/T163ReviewMySqlIT.java) 六项探针，分别覆盖三种生产通知交接、一个提交后通知交错、一个取消历史摘要、一个跨后续状态变化的幂等重放；复用既有测试继承关系、HTTP 夹具和数据库保护，不是另建测试工程或环境。

另外生成本次输入哈希、运行元数据、结构化证据采集器、开发库只读前后态和日志追加验签；未改第 1 步报告、正式规则、`backend/src` 或配置。仅日志追加与本审查 MD 是本步要求的文档修改。

未重跑前端/live、全部其它 IT、外部真实 AI、外部邮件提供商或生产容量测试。旧执行及本次失败证据保持原样；R-01～R-04 尚未修复，不以原回归通过替代反例验收。
