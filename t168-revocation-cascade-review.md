# T168 第 2 步：现场通知与邮件重试补修对抗性审查

日期：2026-12-11（Asia/Shanghai）。任务编号：**T168**。

**审查结论：不通过，仍有 1 项 P2 阻断缺陷，已由两个反例复现；包 4 不关闭。**

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。派发要求审查 max，不作为运行端证明。

## 一、提示词要求的

### 1. 接手位置与证据沿用

本次接手时，前序审查已经完成回归、反例执行、快照探针纠正及开发库前后取证，尚未生成本审查 MD，也未追加第 2 步审查日志。沿用这些结果，未推倒重做。

审查原始输入为 [t168-review-input.json](backend/target/t168-review-input.json)，开始于 **21:35:04.290680 +08:00**，HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`。接手后于 **22:53:40.318135 +08:00** 重新核对：

- **385/385 个 backend/src 文件**与审查输入及 T168 执行结束哈希一致，新增、修改、删除均为 0。
- 47 份安全 XML、8 份验收 IT XML、1 份纠正后的单项探针 XML，共 **56 份**，均符合所属运行开始时间的新鲜度要求，且哈希与已保存审查证据一致。
- 原报告、正式 docs/01、docs/02、pom、旧探针、失败日志等 **18 项保护文件**未变；审查原始日志哈希一致。
- `remediation-log.md` 原 **667623 字节**仍完整，SHA-256 为 `5125A126941525388A6FDD5D95AE2904BA7F4C2083A7DC7D17D375F547232C26`，尚无本步审查追加。

接手核验见 [t168-review-resume-verification.json](backend/target/t168-review-resume-verification.json)。接手后没有重复执行已经完成且输入未变的测试，也没有再次连接数据库；下文运行数字及数据库窗口均来自**本步骤中断前的实跑**，不是接手后新跑的结果。

### 2. 必须修复的发现

#### T168-REV-01 / P2 / OWNED_DEFECT：无关事项授权仍可用于现场通知重试及结果读取

**触发与错误结果。** 同一组织、同一市集的工作人员同时具有报名审核协助和现场操作协助授权。现场操作协助被正式撤销、现场通知责任已转管理员后，该人员仍能凭剩余的报名审核协助授权调用现场通知邮件重试；在邮件发送期间失去现场授权，也仍能读取重试结果。两种情况均返回 **200**，应按本任务失权读取合同返回中性 **404**。

**代码证据。** [NotificationMapper.xml:219](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L219) 的 `followupScopeFilter` 允许同场任意有效 `market_authorization`，未核对 `authorization_scope_code`；其另一分支还允许当前审单指派。该筛选被发送前的 [prepareRetry:97](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L97) 和结果写回后的 [finishRetry:113](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L113) 共用。

`currentOwner` 已用来源对应的事项权限核验 **owner**，但这不等于核验**调用人**的现场事项权限。`followupAccess` 只解析角色与组织；调用人仍可从上述“同场任意授权”分支获准。这与 [docs/01:49](docs/01-产品需求与业务规则.md#L49) 的组织、活动、事项、有效期交集要求，以及 [现场读取入口:578](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L578) 明确要求 `ONSITE_OPERATION_ASSIST` 的行为不一致。

**真实来源。** 两个反例均由正式现场 HTTP 操作生成 `HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}` / `TODO_REVIEW_REMINDER`，取给管理员的那条通知；未用 SQL 伪造通知、撤权或重试结果。账号、认证等前置沿用既有隔离测试夹具。

| 反例 | 实际结果 | 原始证据 |
|---|---|---|
| **发送前已失去现场权限**：正式撤现场授权 200，保留报名审核协助；直接读取现场对象已 404；随后重试现场通知。 | 重试 **200**，EMAIL 尝试数 **1→2**，返回现场通知详情；owner 已是管理员 113，PENDING/version=1。该例邮箱缺失，渠道为 FAILED，不能声称真实邮件已发出。 | [t168-review-probes.log:135](backend/target/t168-review-probes.log#L135)，请求 ID `req_09d1c3716297509bf5b162d2143eb335`；`reviewRetryCannotUseUnrelatedRemainingAuthorizationForOnsiteFollowup`。 |
| **发送期间失去现场权限**：先合法开始重试，暂停事务外邮件方法；正式撤现场授权 200，现场对象读取 404、owner 已交接；再放行邮件结果。 | 渠道尝试 **+1**、记录 SENT，管理员 129 的责任及 PENDING/version=1 保留，但旧调用人仍获 **200**，读到现场摘要、动作路径、收件账号及渠道结果。此处 SENT 是探针注入的受理结果，不是外部服务商证明。 | [同日志:284](backend/target/t168-review-probes.log#L284)，请求 ID `req_dfd79226c794ef94d698eff541931eef`；`reviewSlowOnsiteRetryCannotReadResultAfterLosingItsSpecificScope`。 |

编号均为隔离测试库虚构账号。两个失败归为**同一项事项权限缺口**，不重复计缺陷。

**影响。** 成功撤去现场事项权限后，同场其它事项授权仍能越界触发重试、写渠道尝试事实并读取现场跟进内容，无法满足“发送前授权”和“结果返回前当前权限”的验收。现有证据限同组织同场的事项隔离，不扩大为已证明跨租户访问、真实邮件投递、新死锁、旧 owner 回写或新事实被覆盖。

**最小修复方向。** 发送前对象访问与结果读取均应使用真实来源推导的治理范围及对应事项权限；同场报名授权或审单指派不能替代现场操作授权。同步核对共用筛选的调用方，保留合法管理员治理、原收件可见范围和租户边界。发送前已失权时不得调用邮件或增加渠道尝试；发送期间失权时仍须提交已发生的渠道事实、保留交接与新版本，再拒绝旧调用人的结果读取。无需修改 DEC-2C-04/05，也不能靠重新授回权限或回滚发送事实解决。

### 3. 原两项补修及相邻边界核对

| 项目 | 本次审查结果 |
|---|---|
| T165-REV-01：来源解析及四类通知 | **PASS**。分配、调整、入场、整改催办各 1 条，**4/4 落库且商户收件可见**。普通整改、复查、HOST 整改提交与到场来源保留；格式错误、真实归属不匹配仍拒绝，未统一填充商户收件范围。 |
| T165-REV-02：SMTP 持锁 | **PASS（事务与锁边界）**。`retryEmail` 为 NOT_SUPPORTED，prepare/finish 为独立短事务；暂停 SMTP 时无活动事务，成员及单场撤权可在放行邮件前完成。未再复现原通知行锁等待。 |
| 重试结果与新事实 | **PASS（已测范围）**。正常成功重试可完成 EMAIL_RETRIED；期间已读、确认、人工完成、角色撤销或停用后的交接均保留；渠道尝试事实独立提交。结果事务建立一致性快照后发生的确认也由锁定当前读保留。 |
| 当前调用人的事项权限 | **FAIL**。角色或成员完全失效时返回 404 的已有用例通过，但仅撤现场授权、保留同场报名授权时仍越权，见 T168-REV-01。 |
| 原三项审查场景 | **3/3 场景通过**，属于本轮 10 项正式 IT。第三场景沿用本次明确的“失权后结果读取 404、渠道事实已提交”合同；不声称未经调整、末尾仍无条件期待 200 的旧第三探针通过。原 target 探针未修改。 |
| 原 T163 四项缺陷的六反例 | **6/6**，属于既有 11 项补修套件，未重复累加。报名责任交接、迟到通知、取消历史摘要和后续停用后的成功重放均保持通过。 |
| 事务、会话、自动级联边界 | 原审计失败回滚、通知故障不回滚主事实、会话与授权竞态回归通过。未发现本次新增自动停止报名、撤公开、撤参加决定、释放摊位、停业或历史修复；正式 DEC 未改。 |

所以原两项问题的直接症状已修复，但**不能据此宣告重试权限全部通过或关闭包 4**。原执行报告的关闭记录保留，由本后续审查明确记录不通过结论。

### 4. 实际测试、统计与失败记录

本步骤已重新执行执行方验收集，最终回归窗口为 **21:38:16.6944748 → 21:49:04.2324039 +08:00**，**21:49:04 BUILD SUCCESS**，见 [t168-review-regression-final.log](backend/target/t168-review-regression-final.log)。接手后复核 XML 新鲜度、内容及哈希后沿用。

| 验证集 | 本步骤实跑结果 |
|---|---|
| 安全／单元／契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| 原撤权专项 | **17/17** |
| 既有通知补修专项 | **11/11**，含原六反例 6/6 |
| 现场通知／重试专项 | **10/10**，含三项审查场景 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过**，0 失败、0 错误 |
| Slice3／Slice4／Slice5 Runtime | **14/14、16/16、11/11** |
| 验收 IT 合计 | **104 项：103 通过、0 失败、0 错误、1 跳过**；17+11+10 专项与 65 其它必测通过分开计数 |
| 新增审查五项，按纠正后的有效结果 | **3 通过、2 失败、0 错误、0 跳过**；两项业务失败对应同一 P2 阻断 |

新增五项中，通过的是角色撤销／停用后保留人工交接和渠道事实、失败邮件不覆盖确认与人工完成、结果事务快照交错；失败的是上表两项现场事项权限反例。

原始探针批次 [t168-review-probes.log](backend/target/t168-review-probes.log) 为 **18 项：15 通过、3 失败、0 错误、0 跳过**，21:52:40 BUILD FAILURE。其中包含未修改的 T165 两项正式来源探针、T168 探针继承的 11 项已通过测试和新增 5 项，不能把 18 项全称新增测试，也不能额外加到 103 项回归数字里。

三项失败中，两项为上述真实权限断言失败；另一项是快照探针错误地对 MyBatis 接口调用 `callRealMethod()`，日志 L138 记录 `Cannot call abstract real method on java object`，未达到预期暂停点。仅修正 **target 内探针**为沿 spy 的原默认委托执行，不改产品代码或预期；该单项随后 **1/1**，**21:55:14 BUILD SUCCESS**，见 [t168-review-snapshot-probe.log](backend/target/t168-review-snapshot-probe.log)。当前该类 XML 只含纠正后的单项，原批次完整结果另保留于 [t168-review-probes-first-results.json](backend/target/t168-review-probes-first-results.json)，没有用单项通过覆盖原业务失败。

另外两次前序尝试也保留：

1. [t168-review-regression.log](backend/target/t168-review-regression.log)：既有工作区外 `.m2/repository/.locks` 写权限受阻，未进入测试。后续沿执行端权限机制运行；接手后未再申请权限或重跑。
2. [t168-review-regression-resumed.log](backend/target/t168-review-regression-resumed.log)：安全 **149 项中 148 通过、1 失败**，失败为本地 TCP SMTP 用例 `smtpClientDeliversToRealTcpServerAndDistinguishesSentFromReadOrConfirmed:106`。最终同组 149/149，但未证明该波动根因消除；不能将首轮失败归为从未发生或已修复。失败摘要保存在 `t168-review-first-smtp-result.json`。

下列 Maven 筛选条件由本步骤留存 XML 的 `it.test` 属性核实；探针编译行给出使用现有类路径的复现方式，不表示接手后新执行。凭据仅由既有入口载入进程环境：

```powershell
. ./backend/target/t160-test-env.ps1
$env:T109_REAL_AI='false'
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,OnsiteNotificationAndRetryMySqlIT#audit*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify

# target 内探针用既有测试类路径编译；原第三探针按新的失权读取合同由正式场景验证
javac -proc:none -encoding UTF-8 -cp <已有测试类路径> -d backend/target/test-classes backend/target/T165ReviewMySqlIT.java backend/target/T168ReviewMySqlIT.java
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=T165ReviewMySqlIT#auditBoothAndEntryOfficialFlowsKeepNotifications+auditDueReminderOfficialFlowKeepsNotification,T168ReviewMySqlIT#review*' failsafe:integration-test failsafe:verify
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=T168ReviewMySqlIT#reviewFinishUsesLockedCurrentVersionAfterItsConsistentSnapshotIsEstablished' failsafe:integration-test failsafe:verify
```

逐项结果、请求 ID、失败消息、源码及 XML 哈希见 [t168-review-evidence.json](backend/target/t168-review-evidence.json)，采集逻辑见 [t168-review-collect.py](backend/target/t168-review-collect.py)。原撤权 **22 次**及通知补修 **2 次**真实 MySQL 等待均复跑通过，按套件统计；邮件暂停和快照 latch 不额外计作 MySQL 等待，也不作为生产吞吐证明。

测试使用既有 `it` profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1、测试 bucket；启动及清表前执行既有库名保护，探针取证也断言精确测试库名。开发库未由 Spring/Flyway 接入。外部 AI 跳过项为 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，不计通过。邮件受理注入用于并发写回验证，不冒充外部服务商验收。

### 5. 开发库只读与历史零变动

证据：[前态](backend/target/t168-review-dev-before.json)、[后态](backend/target/t168-review-dev-after.json)、[元数据](backend/target/t168-review-dev-metadata.json)。

- 本步骤取证窗口为 **21:35:11.2650431 → 21:55:37.3647415 +08:00**。前态在实跑前保存，接手后没有重建前态或冒充重新查询。
- MySQL CLI 显式 READ ONLY 一致性事务，实际 `transaction_read_only=1`，MySQL 8.4.11。**53 张业务表、653 列，逐表行数与全字段逐行摘要 53/53 相同**。
- 前后总 SHA-256 均为 **C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B**，5 行异常引用及全字段摘要未变。
- 数值元数据核实含 Flyway 为 **V29、54 表、663 列**，无 session_version。原摘要字符串 MAX(version)=9 的记录保留，以数值 MAX 核实 29。
- 在该取证时刻，无有效角色且仍有未撤销未过期 Refresh 的账号 **0**；失效组织相关市集 **20**，其中 10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED、10 条 STARTED/STOPPED/UNPUBLISHED。只登记，未补跑历史级联或修复 UPDATE。

五行 `WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7` 异常保持原状：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

摘要只证明窗口前后可观察状态相同，不排除第三方在窗口中修改后完全还原的瞬时变化。接手后工作仅为磁盘证据复核与文档留档。

### 6. 范围、留档及逐项验收

T167 与 T168 联合补修仍为 **5 个既有文件修改、1 个新增、0 删除，共 6 文件（4 生产、2 测试）**；T168 单独为 1 个既有通知单测修改、1 个正式 IT 新增。四个生产文件初稿来自 T167，未被本步骤改写。本步审查 **385 个源码／资源／正式测试文件均未变**。这些哈希清单没有完整旧源码，不构成全工作区前态或逐行 diff 证明；累积的 dirty/untracked 不归为本步修改。

`remediation-log.md` 末尾纯追加 **T168 第 2 步审查**，保留原执行报告及关闭记录、全部旧日志和失败证据。本次追加核验旧前缀字节及 SHA-256，见 [t168-review-append-verification.json](backend/target/t168-review-append-verification.json)。

| 验收项 | 审查结论 |
|---|---|
| REV-01 来源、正式落库与商户收件 | **PASS**，四类 4/4，普通及 HOST 路径保留，保护未删除 |
| REV-02 事务外 SMTP、慢邮件期间撤权 | **PASS（锁边界）**；未再次复现原持锁网络等待 |
| 重试期间版本、新事实与渠道事实 | **PASS（已测范围）**，含纠正后快照交错；不冒充任意交错证明 |
| 重试发送前及返回前的当前事项权限 | **FAIL**，T168-REV-01，同场无关授权绕过，两个反例 |
| 原三场景、六反例 | **PASS（当前合同范围）**，3/3、6/6，均为相应正式套件子集 |
| 安全与相关 IT 回归 | 原验收集 **149 安全 + 103 必测 IT 通过**，另 1 可选 AI 跳过；新增审查两项业务断言失败，不能判整体验收通过 |
| 开发库、异常行、DEC 边界 | **PASS（所述窗口及范围）**，53/53 摘要一致、5 行未动、0/20 只登记 |
| 审查 MD 与日志追加 | **完成**，旧内容及原关闭记录保留，追加后验签 |
| 最终结论与包 4 | **不通过，不关闭**。先补齐调用人的现场事项权限判定并复测两个反例；本步骤仅审查，未代作修复 |

## 二、agent 自己加的

没有新增产品功能或修复业务实现。前序审查在既有 `backend/target` 内添加 [T168ReviewMySqlIT.java](backend/target/T168ReviewMySqlIT.java) 五项探针，覆盖角色撤销／停用与人工交接、失败邮件与收件确认、结果事务快照，以及发送前／发送期间失去现场授权。它们复用现有测试工程、HTTP 夹具、数据库保护和生产实现，不是另建测试工程或环境。

本次接手仅增加证据完整性核验、审查报告及日志追加验签，没有再跑测试、连接数据库或修改正式源码。未建备份、分支、沙箱、数据库或隔离环境，未部署候选服务、重启容器、引入依赖或执行 Git 写操作。

未重跑前端/live、全部其它 IT、外部真实 AI、外部邮件服务商或生产容量。**最终结论：修复 T168-REV-01 前，包 4 不关闭。**
