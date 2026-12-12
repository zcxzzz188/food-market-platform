# T171 第 2 步：通知跟进事项权限补修对抗性审查

日期：2026-12-12（Asia/Shanghai）。任务编号：**T171**。

**审查结论：不通过，剩余 1 项 P2 阻断缺陷；建议补修档位 `high`。包 4 不关闭。** 原两个邮件反例均已转绿，但人工跟进仍可在撤权完成后按旧授权完成新责任人的待跟进事项。

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。本步骤独立核对源码、差异并重新实跑，不以步骤 1 自称通过作为依据；不将其表述为跨模型独立审查通过。

实际执行模型及实际生效推理档位：**执行端未提供，无法核验**。

## 一、提示词要求的

### 1. 接续位置、差异及范围

先检查 Git 状态、diff 和相关文件，保留原有 dirty/untracked 内容。HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`。本步骤在 **02:18:03 +08:00** 已保存 [审查输入](backend/target/t171-review-input.json)及 02:18:09 的开发库前态；此前回归运行到首个 IT 启动时会话中断，未留下完成汇总。接手后沿用输入及前态，保留中断日志，以新日志补跑未完成的审查验证。

[接手续核](backend/target/t171-review-resume-verification.json)确认 **385/385 个 backend/src 文件及 16 项保护文件未变**，原日志前缀完整。最终再次核对仍全部一致；本步没有修改业务实现或正式测试。

步骤 1 的实际源码增量仅为下列 **2 个既有文件修改，0 新增、0 删除**：

| 文件 | 已核实的补修 |
|---|---|
| [NotificationMapper.xml](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L32) | 根据已解析的真实申请、现场或整改对象确定事项，四个跟进查询共用治理 JOIN 和权限筛选；限定授权 scope、审单指派、owner/creator 与管理员分支；锁定读限定 `FOR UPDATE OF n`。 |
| [OnsiteNotificationAndRetryMySqlIT.java](backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java#L252) | 固化原两个反例，增加权限矩阵、owner/creator 旁路和组织/场次隔离验证；原 10 项保留，共 15 项。 |

对 [本轮逐行补丁](backend/target/t171-owned-change.patch)另外按统一差异格式逐块逆向应用到当前文本，**两份复原原文的字节 SHA-256 均与步骤 1 执行前输入匹配**，没有只采信原生成器的通过标记。结果见 [审查差异验签](backend/target/t171-review-diff-verification.json)。逆向文本仅在内存中使用，没有写出备份或建立 Git 基线。

未发现本轮新增 Service、Controller、表、迁移、依赖、管理 API 或前端功能。正式规则、pom、原执行/审查报告均未变。清单覆盖 backend/src 和列出的保护文件，不将它扩大为全工作区前态，也不把累积 `git diff HEAD` 归为 T171 改动。

### 2. 阻断：T171-REV-01 / P2 / OWNED_DEFECT

**问题：人工跟进的事务快照可保留已撤销的事项授权，撤权提交后仍完成管理员承接的待跟进事项。**

**代码证据。** [NoticeServiceImpl.recordFollowup](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L209)先在事务内调用 `resolveFollowupScope` 普通读角色、账号和成员，再执行对象锁定查询；没有先进入邮件 prepare/finish 和撤权共同使用的协调边界。角色读取见 [ScopeGuardImpl.java](backend/src/main/java/com/zcx/service/impl/ScopeGuardImpl.java#L52)。新筛选的事项授权仍位于 [NotificationMapper.xml](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L232)的 EXISTS 子查询中；外层 [锁定查询](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L423)仅声明 `FOR UPDATE OF n`。加上正确的 scope 条件，仍不足以保证这个事务按照撤权后的授权事实判断。

**确定性交错。** [审查探针](backend/target/T171ReviewMySqlIT.java)的 `reviewManualFollowupRechecksSpecificScopeAfterRevocationCommits`：

1. 使用正式现场 HTTP 生成 `HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}` / `TODO_REVIEW_REMINDER`，工作人员具有报名及现场两种授权。
2. 工作人员发起正式人工跟进 HTTP；在角色读取后、调用真实对象查询前，用 Mapper spy 的 latch 暂停该事务。放行后仍调用原 Mapper，未替换查询结果。
3. 管理员正式撤销现场授权，HTTP **200**；独立请求读取现场对象已为 **404**；原通知已交管理员，状态 **PENDING/version=1**。报名授权仍保留。
4. 放行人工跟进。真实查询及 UPDATE 成功，HTTP 返回 **200**，将通知改为 **RESOLVED / MANUAL_CONTACT / version=2**，操作人为已失去现场事项权限的工作人员。

证据：[t171-review-probes-resumed.log 第129行](backend/target/t171-review-probes-resumed.log#L129)，请求 ID `req_0ab5e31d4a82c136f6662c464b367096`：

| 字段 | 撤权已提交、人工对象查询尚未放行 | 人工跟进完成后 |
|---|---|---|
| HTTP | 撤权 200；直接现场读取 404 | 人工跟进 **200，应为404** |
| owner_account_id | 1，管理员 | 1，管理员 |
| followup_status_code | PENDING | **RESOLVED** |
| followup_channel_code | null | MANUAL_CONTACT |
| followup_by_account_id | null | **3，已失去现场权限的工作人员** |
| version | 1 | **2** |

账号编号均为既有测试库虚构夹具。原收件、读取和确认字段没有被改写；错误是越权完成跟进，而不是 owner 被写回旧人员。探针没有用 SQL 伪造通知、撤权或人工完成结果，也没有把 latch 调度算作 MySQL 锁等待。

**影响及边界。** 成功撤去现场事项后，已开始但尚未执行对象判权的人工请求仍能借旧事务视图完成新责任人的待办跟进。若人工完成先于撤权，PENDING 责任原本不应再被交接；若撤权先完成，旧调用人应被拒绝，当前结果不能用这两种合法顺序解释。证据限同组织、同场次的事项隔离及人工跟进交错；没有复现新的邮件持锁、跨租户访问、死锁或开发库数据修改。

**针对性建议：`high`。** 在人工跟进读取任何授权快照、锁通知之前，复用现有撤权协调协议，并按已有父行、账号、通知顺序完成当前判权与写入，使人工完成和撤权互斥。不能只在持通知锁后给授权子查询补锁，以免引入与撤权相反的等待顺序；也不能借重试、重新授回权限或回滚既成渠道事实掩盖。补修范围集中，已有邮件短事务协议可复用，尚无证据需要新增表、API 或机制重做。

补修验收应使本反例转为 404 且保留交接后的 PENDING/version，同时验证人工先完成、撤权先完成两种顺序，以及原两个邮件反例、权限矩阵和新事实保留。此问题属于本任务明确要求覆盖的共用人工跟进入口，仍阻断包 4 关闭。本步骤仅审查，未代作修复。

### 3. 两个原反例及其它权限边界

原 T168 探针源码受保护且未修改，按原方法和原预期另外实跑，两个反例 **2/2 通过**：

| 反例 | 本次审查实际结果 | 独立复跑证据 |
|---|---|---|
| 发送前已失去现场授权，保留报名授权 | **404**；未调用邮件入口；渠道尝试增量 **0**。 | 探针日志 L73，`req_2c9290f8a49e39d20e7919a5d35ddccd`。 |
| 发送期间撤现场授权，保留报名授权 | **404**；渠道尝试 **+1** 已提交；管理员承接、PENDING/version 及其它通知事实保持。 | 同日志 L75，`req_903faa5306931f10b9bd7389b6ae2ad0`。 |

步骤 1 固化的两个反例也在本次回归通过：`t171-review-regression-resumed.log` L295、L301，分别为 `req_f84608d342275b890b84e038b45bbc17`、`req_61c8b482e691d97a10aaba0b72129e09`。两套结果分别计数，不把重复验证当成新增用例。

已确认以下补修行为：

- 四个查询均使用相同真实来源与事项筛选，列表在分页前过滤。现场要求 ONSITE_OPERATION_ASSIST，报名要求 APPLICATION_REVIEW_ASSIST；当前审单指派仅支持已解析的报名对象。相同 TODO_REVIEW_REMINDER 类型的报名、现场通知按真实业务归属区分。
- 稳态下仅报名授权、仅审单指派，以及保留旧 owner/creator 字段均不能读、重试或人工完成现场通知；双授权、仅现场、仅报名、合法当前审单指派的对应权限矩阵通过。
- 跨组织、其它场次不能代替本场权限；本组织管理员治理与商户原收件保持。原报名责任、迟到通知、取消历史、成功幂等重放六反例仍通过。
- 另以测试库时间窗前置验证现场授权已过期及尚未生效两种情况：四查询拒绝该现场对象，重试/人工跟进均 404，渠道增量 0、通知事实不变。原业务通知仍由正式 HTTP 生成。
- SMTP 仍位于独立短事务之间；角色撤销/停用、读取/确认、人工完成及结果事务快照变化后的交接和渠道事实保留用例通过。成功邮件受理分支是探针注入，不能冒充外部邮件服务商验收。

以上不能替代第 2 节的人工并发判权；稳态筛选通过不等于该入口的撤权事务边界已经补齐。

### 4. 本步骤实际测试及失败留存

回归窗口 **02:22:18.9035804 → 02:31:33.0083176 +08:00，BUILD SUCCESS**；原始日志：[t171-review-regression-resumed.log](backend/target/t171-review-regression-resumed.log)。

| 验证集 | 本次审查实跑 |
|---|---|
| 安全/单元/契约，47 套 | **149/149**，0 失败、错误、跳过 |
| 原撤权专项 | **17/17** |
| 既有通知补修专项 | **11/11**，含原六反例 |
| 现场通知与重试专项 | **15/15**，含本轮固化两个反例及权限矩阵 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过** |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| 回归 IT 合计 | **109 项：108 通过、0 失败、0 错误、1 跳过** |

跳过 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，T109_REAL_AI 未启用，不计通过。

审查探针窗口 **02:31:49.0384778 → 02:33:08.5614005 +08:00，BUILD FAILURE**；原始日志：[t171-review-probes-resumed.log](backend/target/t171-review-probes-resumed.log)。

| 探针分组 | 实际结果 |
|---|---|
| 保留的 T168 五项 | **5/5**：原两个权限反例、角色撤销/停用、失败邮件保留新事实、结果事务快照 |
| 新增审查两项 | **1 通过、1 失败**：授权时间窗通过；人工跟进撤权交错失败 |
| 本批合计 | **7 项：6 通过、1 失败、0 错误、0 跳过** |

失败到达真实业务断言：应 404 实为 200，且通知从交接后的 PENDING/version=1 变为 RESOLVED/version=2；没有装配、认证前置或环境错误。两个断言失败同属一项缺陷、一个测试，不重复计缺陷。7 项不再加进 108 项回归通过数，六反例也仅为 11 项的子集。

[结构化证据](backend/target/t171-review-evidence.json)核对 **47 份安全 XML、8 份回归 IT XML、2 份探针 XML** 的运行新鲜度及哈希，保存逐项结果、失败消息、请求证据、源码/保护文件及数据库比对。采集器不采集 XML 的环境属性，不把旧报告混入本次统计。

本步实际命令入口为 [审查续跑脚本](backend/target/t171-review-resumed-run.ps1)的 `-Stage regression`、`-Stage probes`；完整 Maven 参数另见对应 `*-run.json`。回归采用原验收集；探针明确选择 T168 的上述五项及 T171 两项，没有把继承测试重复跑入探针统计。探针用已有 Failsafe/Surefire 类路径和 `javac -proc:none -encoding UTF-8` 编译至既有 target/test-classes，未更改 pom 或正式测试目录。

保留两项前序运行记录：[Maven 锁权限失败](backend/target/t171-review-regression-lock-failure.log)未进入测试；[会话中断日志](backend/target/t171-review-regression.log)没有最终 IT 汇总，不计整组通过。本次经执行端权限机制写既有 .m2 锁文件，未遗留审批拒绝；最终回归通过也不抹去本次探针业务失败或历轮 SMTP 波动记录。

全部写入测试仅使用既有工程、it profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1 和既有测试 bucket；启动和清表前执行既有库名保护，探针另核对精确库名。没有创建数据库、测试工程、venv、沙箱或环境，没有部署候选服务或重启容器。

### 5. 开发库只读、历史与留档

沿用本步骤中断前保存的 [前态](backend/target/t171-review-dev-before.json)，在本次实跑后取得 [后态](backend/target/t171-review-dev-after.json)，窗口 **02:18:09.3765269 → 02:34:05.2793117 +08:00**。前态没有事后重建。

- CLI 显式 READ ONLY 一致性事务，实际 transaction_read_only=1；开发库没有经 Spring/Flyway 接入。
- **53 张业务表、653 列，逐表行数及全字段逐行摘要 53/53 一致**，总 SHA-256 均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`；5 行历史异常引用及全字段摘要相同。
- [只读元数据](backend/target/t171-review-dev-metadata.json)确认 **V29、54 表、663 列**、无 session_version；原摘要中的字符串 MAX(version)=9 保留，以数值 MAX 核实 29。
- 无有效角色且仍有未撤销未过期 Refresh 的账号为 **0**；失效组织相关市集仍为 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED。只登记，不修复或补跑历史级联。

5 行 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7 异常保持：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

摘要仅证明窗口前后可观察数据相同，不排除第三方瞬时修改后完全还原。没有开发库修复 UPDATE、自动停招/撤公开、改参加决定、释放摊位或停业；正式 DEC-2C-04/05 未改。

`remediation-log.md` 末尾纯追加 T171 第 2 步，保留原 **674366 字节**全部内容。追加验签和报告哈希见 [t171-review-append-verification.json](backend/target/t171-review-append-verification.json)。

**最终结论：原两个邮件反例 PASS；人工跟进撤权交错 FAIL。修复 T171-REV-01 前包 4 不关闭，补修建议档位 `high`。**

## 二、agent 自己加的

没有新增产品功能、正式测试或业务修复。为审查共用人工入口及有效期边界，仅在既有 backend/target 新增 [T171ReviewMySqlIT.java](backend/target/T171ReviewMySqlIT.java)两项探针；复用现有 HTTP 夹具、MySQL 和保护机制。权限时间窗使用明确的测试库 SQL 前置，人工交错的通知、撤权和跟进均走正式流程。

另新增续跑输入核验、独立补丁验签、运行脚本/元数据、证据采集器、只读后态/元数据及日志追加验签，均为取证产物。原 T168 探针、步骤 1 报告、旧日志、385 个源码文件和正式规则没有被修改；没有 Git 写操作或另建备份、分支、测试工程、数据库及环境。

未验证前端/live、外部真实 AI、外部邮件服务商或生产容量；有限交错不代表全系统任意交错证明。本步骤留下的人工跟进缺陷尚未修复。
