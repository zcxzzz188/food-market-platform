# T173 第 2 步：人工跟进撤权互斥补修审查

日期：2026-12-12（Asia/Shanghai）。任务编号：**T173**。

**审查结论：通过。T171-REV-01 在本次验收范围内修复成立，未发现剩余阻断项；包 4 按 T173 明确验收范围关闭。**

性质：**GPT 审查（非跨模型独立审查）**。本步骤独立核对补丁、源码与实际执行结果，重新运行完整验收集并增加事务取证，不以步骤 1 的自检结论代替审查。

实际执行模型及实际生效推理档位：**执行端未提供，无法核验**。

## 一、提示词要求的

### 1. 增量、调用链与事务传播

审查输入保存于 **03:29:59.362151 +08:00**，HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`，见 [输入](backend/target/t173-review-input.json)。保留原有 dirty/untracked 内容；没有 Git 写操作、备份、分支或重新建立源码基线。

步骤 1 的实际源码增量为 **3 个既有文件修改，0 新增、0 删除（2 生产、1 测试）**：

| 文件 | 审查确认的改动及作用 |
|---|---|
| [NoticeServiceImpl.java:209](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L209) | 人工写事务的首个服务调用是第 213 行 `delivery.prepareFollowup`，第 214 行才解析角色。之后的事项判权、版本校验、UPDATE、必要审计、结果及渠道读取均留在该事务。 |
| [NotificationDeliveryService.java:90](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L90) | 新增 `MANDATORY / rollbackFor=Exception` 准备入口，经注入的 Spring 服务代理加入外层人工事务；复用 `serialize()` 与 `lockCurrent()`，没有独立提交，也没有调用 SMTP。 |
| [OnsiteNotificationAndRetryMySqlIT.java:264](backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java#L264) | 保留原 15 项，增加撤权先行、人工先行、必要审计回滚及 MANDATORY 代理约束、授权期限四项，共 19 项；Mapper spy 只调度真实调用。 |

另用与步骤 1 生成器不同的通用算法，按统一补丁逐块逆向应用到当前文本，**3/3 复原原文的字节 SHA-256 与执行前输入完全一致**。复原只在内存中进行，见 [独立差异验签](backend/target/t173-review-diff-verification.json)。不能由此扩大为全工作区前态或将累计 `git diff HEAD` 归给本轮。

锁的实际链路为：`recordFollowup` 外层事务 → Spring 代理的 MANDATORY 准备 → 固定 PLATFORM_ADMIN 角色行 X 锁 → 来源解析 → 市集 S → 组织 S → 调用人及责任账号 S → 通知行 X → 当前事项判权、更新、必要审计、结果读取 → **外层事务提交**。`lockCurrent` 的普通对象读取也在协调锁取得之后；源码没有先建角色/授权快照再补锁。

协调 SQL 仍为 [RevocationCascadeMapper.xml:4](backend/src/main/resources/mapper/identity/RevocationCascadeMapper.xml#L4) 的固定角色行 `FOR UPDATE`。NotificationMapper Java/XML、RevocationCascadeMapper、正式接口、来源解析和邮件两阶段协议均未修改；未改变隔离级别，未调用 REQUIRES_NEW 的 `prepareRetry` 作为人工准备。

本步骤结束核对 **385/385 个 backend/src 文件、37 项保护文件全部未变**；本步没有代作业务修复或修改正式测试。

### 2. 两个顺序、锁取得时机与持有到提交

先完整复跑步骤 1 的正式用例，再用两个 target 内审查探针在更低的协调 SQL 和必要审计处取证；通知、人工跟进和撤授权均走真实 HTTP。

| 场景 | 本次实际结果与证据 |
|---|---|
| **撤权先提交：正式用例** | 人工在协调准备前暂停；撤现场授权 200、直接现场读取 404，通知交管理员后为 PENDING/version=1。放行人工后 **404 / 404001**，完整通知快照和目标审计计数不变，无 NOTICE_FOLLOWUP_RESOLVED。见 [回归日志 L293](backend/target/t173-review-regression.log#L293)，请求 `req_e647217981d804409e6c1173bcb6eded`。 |
| **撤权先持锁：独立取证** | 正式撤权取得真实协调锁后暂停；人工在 `business_role` 上真实等待。等待期间，针对该调用人的**角色解析次数为 0，通知准备读取次数为 0**。释放撤权后撤权 200、人工 404；仍为管理员 owner=1、PENDING/version=1，无完成人工审计。见 [探针日志 L127](backend/target/t173-review-probes.log#L127)，请求 `req_3e4856b9cc78f84cd07e76364e066bf7`。 |
| **人工先行：正式用例** | 人工准备已返回，UPDATE 与必要审计已执行，结果读取前暂停；独立连接仍看到原 PENDING 和零完成审计。撤权真实等待 `business_role`；人工放行 200 提交后撤权 200。保留 RESOLVED/MANUAL_CONTACT、原 owner、工作人员完成人、备注及 version+1，审计恰好 1 条。见 [回归日志 L307](backend/target/t173-review-regression.log#L307)。 |
| **人工先行：独立事务取证** | 在真实必要审计已写入、尚未返回时暂停；协调锁与审计使用**同一数据库连接**，事务同步回调尚未完成，外部连接看不到未提交事实。撤权真实等待协调锁；放行后人工 200、撤权 200，事务回调确认 COMMITTED，人工完成字段保留。见 [探针日志 L128](backend/target/t173-review-probes.log#L128)，请求 `req_cd92c490c0305c53cc4c8321b7ca498f`。 |

等待均用 `performance_schema.data_lock_waits` 与 `data_locks` 观察实际业务角色行 X 锁，latch 只安排顺序。独立取证同时检查了准备没有提前提交、人工写入没有提前对外可见、必要审计与协调锁属于同一事务；不是仅以相同连接号或方法注解推断正确。

原 T171 target 探针及失败日志保持原样。旧“持协调锁后仍同步要求撤权先返回”的暂停点不再直接运行；依要求改在协调锁前安排撤权先行，并另测人工持锁先行，保留 404、状态不变和真实数据库等待断言。

### 3. 原邮件反例、共用权限与故障原子性

原 T168 两个邮件反例的**未修改源码、原方法、原预期**另行实跑，**2/2 通过**：

| 原反例 | 本次实际结果 |
|---|---|
| 发送前撤现场授权，保留同场报名授权 | **404 / 404001**，没有调用邮件发送，渠道尝试增量 **0**，通知保持管理员承接的 PENDING/version。见 [探针日志 L74](backend/target/t173-review-probes.log#L74)，请求 `req_ccbb036a9bee8f1de175fd22c7ba2371`。 |
| 合法发送期间撤现场授权 | SMTP 暂停点无活动事务，撤权可先完成；渠道尝试 **+1** 已提交，交接、新版本及通知事实保持，旧调用人读取结果 **404**。见 [探针日志 L75](backend/target/t173-review-probes.log#L75)，请求 `req_96db7085b4dca0703dff35b2f877a0e1`。邮件成功受理为测试注入，不是外部提供商证明。 |

正式 19 项专项中的两个对应邮件用例也通过；这是独立重验，**不把同一场景重复加进 112 项回归通过数**。

共用权限矩阵、仅现场/仅报名/仅当前审单指派、双授权、owner/creator 旁路、已过期及未来生效、组织/场次隔离，以及列表/对象查询/重试/人工跟进和合法管理员、商户收件均在正式专项重新通过。授权与指派矩阵、时间窗及旧 owner 前置使用明确的测试库夹具 SQL；没有用 SQL 伪造被测通知、正式撤权或人工完成结果。

必要审计故障下人工实际 **503**，通知全字段快照与审计计数整笔回滚；解除测试故障后合法动作 200。无外层事务调用准备方法，经真实 Spring 代理抛 `IllegalTransactionStateException`，确认 MANDATORY 没有悄悄新建事务。见 [回归日志 L309](backend/target/t173-review-regression.log#L309)。邮件网络仍在独立短事务之间；已读/确认、人工完成、交接及邮件渠道事实保留的既有用例通过。

### 4. 本步骤重新实跑的回归与计数

回归窗口 **03:30:18.0763505 → 03:38:13.5449601 +08:00，BUILD SUCCESS**。探针窗口 **03:38:30.4659173 → 03:39:34.8400684 +08:00，BUILD SUCCESS**。

| 验证集 | 本步骤实际结果 |
|---|---|
| 安全/单元/契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| RevocationCascadeMySqlIT | **17/17** |
| RevocationNotificationMySqlIT | **11/11**，原六反例 6/6 为其子集 |
| OnsiteNotificationAndRetryMySqlIT | **19/19**，含原邮件反例、人工两个顺序及权限矩阵 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过** |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| 回归 IT 合计 | **113 项：112 通过、0 失败、0 错误、1 跳过**；17+11+19 专项与 65 其它必测分开统计 |
| 单列审查探针 | **4/4**：两项新的协调/事务取证，另两项为未改的 T168 原邮件反例；不将继承的其它用例混入 |

跳过项是 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，T109_REAL_AI 未启用，不计通过。

[结构化证据](backend/target/t173-review-evidence.json)核对 **57 份 XML**（47 安全、8 回归 IT、2 探针），逐份检查属于本轮执行时间窗并保存哈希、逐项结果及失败/跳过消息。没有采集 XML 环境属性，也没有将旧失败 XML 混入新统计。

原撤权 22 次、通知创建互斥 2 次真实等待重新通过；原日志 25 条标记中有 1 条为通知撤权先行的辅助方法重复标记，按场景计为 **22+2**。正式人工先行的 1 次和本步骤两项取证的 2 次等待另列，不把 latch 或重复标记计成新等待。

实际入口：

```powershell
& ./backend/target/t173-review-run.ps1 -Stage regression
& ./backend/target/t173-review-run.ps1 -Stage probes
```

脚本使用既有环境入口，仅载入进程凭据，不输出秘密。完整 Maven 参数见 [回归运行元数据](backend/target/t173-review-regression-run.json)及 [探针运行元数据](backend/target/t173-review-probes-run.json)。target 探针使用已有 XML 的测试类路径，以 `javac -proc:none -encoding UTF-8` 编译至既有 target/test-classes，[编译记录](backend/target/t173-review-probe-compile-run.json)退出码为 0；没有改变 pom。

全部写测试沿用既有工程、it profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1 和既有测试 bucket。启动前、清表前及取证输出均检查测试库；没有建立新数据库或隔离环境。Maven 经执行端权限机制使用既有 .m2 锁文件，无自动审批拒绝遗留。

本步骤编译、回归及探针均首轮通过；早期辅助读取有路径通配和 PowerShell 区间参数错误，改用实际文件名及明确行段后完成，不计为测试失败或通过。步骤 1 的编译/spy 调度失败、原 T171 业务反例和历轮 SMTP 波动日志均保留；本轮全绿不证明历史波动根因已经消除。

### 5. 开发库只读、历史及边界

本步骤开发库取证窗口为 **03:30:05.7979027 → 03:40:04.4455177 +08:00**；前态在实跑前取得，未事后重建。见 [前态](backend/target/t173-review-dev-before.json)、[后态](backend/target/t173-review-dev-after.json)、[只读数值元数据](backend/target/t173-review-dev-metadata.json)。

- CLI 显式 READ ONLY 一致性事务，实际 `transaction_read_only=1`、MySQL 8.4.11；开发库未由 Spring/Flyway 接入。
- **53 张业务表、653 列，逐表行数及全字段逐行 SHA-256 摘要 53/53 相同**，前后总摘要均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`。
- 5 行 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7 历史异常引用及全字段摘要一致，未修复。
- 数值元数据确认 **V29、54 表、663 列、无 session_version**；原摘要算法的字符串 MAX(version)=9 保留，不能误写成 V9。
- 无有效角色且有未撤销、未过期 Refresh 的账号 **0**；失效组织相关市集 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED。只登记，未修复或补跑历史级联。

摘要只证明所述窗口前后可观察数据相同，不排除外部瞬时修改后完全还原。没有自动停招/撤公开、改参加决定、释放摊位或停业；正式 DEC-2C-04/05 未改。没有新增表、迁移、依赖、Controller、管理 API、前端功能、venv、测试工程、沙箱或环境，也没有部署服务或重启容器。

### 6. 验收结论与留档

| 验收项 | 审查结论 |
|---|---|
| T171-REV-01 撤权先行 | **PASS**：人工 404，管理员承接的 PENDING/version 保持，无越权完成审计 |
| 人工先行及持锁至提交 | **PASS**：撤权真实等待；人工完成先提交，随后撤权不覆盖完成事实 |
| 锁取得早于授权读取、MANDATORY 代理 | **PASS**：等待时零角色/通知读取；同事务审计、无准备提前提交、代理传播约束成立 |
| 邮件反例、事项与租户隔离、合法路径 | **PASS**：原两反例按未改源码独立 2/2，正式权限矩阵和邮件事务边界通过 |
| 审计原子性及回归 | **PASS**：故障整笔回滚；149 安全、112 必测 IT、单列 4 探针通过，1 外部 AI 明确跳过 |
| 历史与改动范围 | **PASS**：53/53 摘要及 5 行异常一致；本步 385 源码与 37 保护文件未改 |
| 剩余缺陷及补修档位 | **本验收范围内未发现剩余阻断项，无需提出补修档位** |
| 包 4 | **按 T173 明确验收范围关闭**；本结论保留 GPT 非跨模型独立审查性质 |

`remediation-log.md` 末尾仅追加本次 T173 第 2 步，通过字节前缀及 SHA-256 核验保留原 **683099 字节**全部内容。见 [追加验签](backend/target/t173-review-append-verification.json)。原执行报告、旧审查结论和失败证据未改写。

未验证前端/live、全部其它 IT、外部真实 AI、外部邮件服务商或生产容量；固定角色协调锁的吞吐及任意全系统交错不在本次证明范围内。

## 二、agent 自己加的

没有新增产品功能、正式测试或代作业务补修。为核验用户要求的锁时机和传播，仅在既有 target 新增 [T173ReviewMySqlIT.java](backend/target/T173ReviewMySqlIT.java) 两项取证探针：正式撤权持锁时确认人工尚未读取角色/通知；人工审计完成但未提交时确认同事务、真实阻塞和提交后事实保留。spy 只暂停并继续真实方法，没有替换查询、撤权或人工结果。

另增加本步输入哈希、通用补丁逆向验签、运行/编译元数据、XML 汇总、只读元数据及追加验签脚本与产物，均在既有 backend/target。它们用于本次要求的审查取证，不是新增机制、工程、数据库或环境。
