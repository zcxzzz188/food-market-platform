# T171 第 1 步：通知跟进事项权限补修执行报告

日期：2026-12-12（Asia/Shanghai）。**步骤 1 补修完成，执行自检通过；步骤 2 审查尚未执行，本报告不代作其结论，不据本步关闭包 4。**

结果：T168-REV-01 两个反例 **2/2 转绿**；安全 **149/149**；IT 共 **109 项，108 通过、0 失败、0 错误、1 项可选外部 AI 跳过**。开发库 **53/53 表摘要一致，5 行历史异常未变**。

实际执行模型及实际生效推理档位：执行端未提供，无法核验。

## 一、提示词要求的

### 1. 依据、输入和改动范围

按 [T170 评估](t170-t168-repair-assessment.md)、[T168 审查](t168-revocation-cascade-review.md)及正式规则的组织、活动、事项、有效期交集实施。保留原有 dirty/untracked 内容，HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`，不将累积 `git diff HEAD` 当成本轮增量。

[执行前输入](backend/target/t171-input.json)于 **01:56:48 +08:00** 留存 385 个 backend/src 文件哈希、9 项保护文件和原日志哈希。本轮源码 **仅修改 2 个既有文件，新增 0、删除 0**：

| 文件 | 补修内容 |
|---|---|
| [NotificationMapper.xml](backend/src/main/resources/mapper/notice/NotificationMapper.xml) | 通过已解析的真实申请、现场或整改记录确定事项；四个跟进查询共用治理 JOIN 和事项筛选；限定授权 scope、审单指派及 owner/creator 分支；保留合法管理员和非活动通知责任人能力。 |
| [OnsiteNotificationAndRetryMySqlIT.java](backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java) | 在既有 IT 固化两个反例，增加四查询权限矩阵、owner/creator 旁路及租户/场次/管理员/商户收件验证；原 10 项保留，共 15 项。 |

没有修改 Java Service、Mapper Java、Controller、配置、迁移、依赖、前端或正式业务规则。

可审查的本轮逐行差异见 [t171-owned-change.patch](backend/target/t171-owned-change.patch)。生成时仅在内存逆向复原两文件旧文本，**2/2 原始字节哈希匹配执行前输入**；验签见 [t171-diff-verification.json](backend/target/t171-diff-verification.json)。原文件与当前文件均为 LF。没有写出源码备份，也没有创建 Git 基线、分支或执行 Git 写操作。

### 2. 共用权限规则与旁路处理

`followupAuthorizationScope` 使用既有 `sourceReference/responsibilityJoins` 解析后的业务对象：

- 真实申请记录对应 `APPLICATION_REVIEW_ASSIST`。
- 真实现场记录，或整改单关联的现场记录，对应 `ONSITE_OPERATION_ASSIST`。
- 当前审单指派只放行已解析的报名事项，不能放行现场通知。

没有按标题、动作路径或单独的通知类型猜测事项。现场到场通知与报名提醒均可使用 `TODO_REVIEW_REMINDER`，仍按各自真实来源区分。

工作人员须同时满足解析后的治理组织、市集、当前成员及有效期，并具对应事项授权；授权原有当前标志、撤销和有效期条件保留。治理范围从真实来源读取，不把商户通知的收件 organizer_id/market_id 统一填值。

已知报名/现场来源不能单凭 owner 或 creator 获准，合法工作人员走当前事项分支；非活动通知原有责任人能力保留。组织管理员按解析后的本组织治理范围访问；只有无法解析治理组织时才保留原 owner 成员归属的回退，不能借另一组织的 owner 关系越过已知业务归属。平台认证及平台治理分支保留。

四个查询全部复用该筛选，在 SQL 分页之前过滤：

| 查询 | 使用位置及验证 |
|---|---|
| `listFollowups` | 正式 HTTP 跟进列表；越权对象不出现在列表。 |
| `selectFollowupByRefForUpdate` | 发送前及人工跟进；权限矩阵另直接验证真实 MySQL 锁定查询。 |
| `selectFollowupViewByRef` | 人工完成后的详情；在权限矩阵中直接验证真实 Mapper 查询。 |
| `selectFollowupViewForRetry` | 发送结果读取；两个反例及权限矩阵验证。 |

锁定查询新增来源关联后明确使用 `FOR UPDATE OF n`，只锁通知行，不对只读业务来源增加写锁。保留既有协调锁→市集/组织父行→账号→通知顺序，以及锁定当前读。

### 3. 两个反例的实际结果

两个场景都由正式现场 HTTP 操作生成 `HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}` 通知，撤现场授权走正式 API。没有 SQL 伪造通知、撤权结果或重试结果。

| 反例 | 最终实跑结果 | 最终请求 ID |
|---|---|---|
| 发送前已失去现场权限，仍保留报名授权 | **404 / 404001**；未调用邮件入口；EMAIL 尝试增量 **0**；通知事实不变；列表、详情及人工跟进同样拒绝。 | `req_c21ef2e8d2812f4181b98dd469043ed6` |
| 发送期间撤现场授权，仍保留报名授权 | SMTP 暂停点无活动事务，撤权在放行邮件前完成；EMAIL 尝试 **+1**、渠道 SENT 已提交；管理员承接及 **PENDING/version=1**、收件/确认/人工跟进字段与写回前快照完全一致；随后返回 **404 / 404001**。 | `req_7080f5c7d8e5bbb6dd9b6a37546199c2` |

第二例的 SENT 为探针注入的邮件受理结果，用于验证结果事务，不能作为外部邮件服务商投递证明。结果事务提交后才由既有外层 Service 返回 404，没有为拒绝响应回滚已发生的渠道事实。

原始证据为 [最终日志](backend/target/t171-final.log)的 `T171-before-send-scope-loss`、`T171-during-send-scope-loss` 标签；[结构化证据](backend/target/t171-evidence-summary.json)逐项保存测试结果、请求 ID、前后快照及 XML 哈希。

### 4. 合法权限及共用入口验证

权限矩阵中的每组都验证四查询、正式重试及正式人工完成：

| 工作人员前置 | 现场跟进 | 报名跟进 |
|---|---|---|
| 双事项授权 | 允许 | 允许 |
| 仅现场授权、无审单指派 | 允许 | 拒绝 |
| 仅报名授权、无审单指派 | 拒绝 | 允许 |
| 仅当前审单指派、无事项授权 | 拒绝 | 允许 |

矩阵使用既有测试库 SQL 定向准备授权/指派组合，以分别隔离各 OR 分支；通知仍由真实业务生成，列表、重试和人工跟进走正式 HTTP。三个非列表 Mapper 查询在真实事务和 MySQL 中另作直接断言，不冒充额外 HTTP 端点。

owner/creator 负向用例仅定向准备保留的旧责任字段，证明这些分支不能替代当前现场权限；不借此修改开发库历史。跨组织管理员/工作人员、其它场次仍有效但本场无权的工作人员被拒绝；本组织管理员仍能人工完成，商户原收件箱保留。权限矩阵、发送前反例及 owner/creator 的负向重试核对零渠道尝试增量及未调用邮件入口。

原有四类现场通知收件、普通整改/复查及 HOST 来源、事务外慢邮件、读取/确认版本变化、人工完成、报名责任交接、迟到创建、取消历史和幂等重放继续通过。原六反例 **6/6** 是既有 11 项套件的子集；本轮两个反例是 15 项套件的子集，均不重复计数。

### 5. 实际测试、命令及失败记录

定向运行 **01:59:38 → 02:02:47 +08:00，BUILD SUCCESS**：通知单测 **4/4**、现场通知与重试 IT **15/15**。证据：[定向日志](backend/target/t171-focused.log)、[运行元数据](backend/target/t171-focused-run.json)。

最终回归 **02:03:01 → 02:13:40 +08:00，BUILD SUCCESS**，结果如下：

| 验证集 | 实际结果 |
|---|---|
| 安全/单元/契约，47 套 | **149/149**，零失败、错误、跳过 |
| 原撤权专项 | **17/17** |
| 既有通知补修专项 | **11/11**，含原六反例 |
| 现场通知与重试专项 | **15/15**，原 10 项 + 本轮 5 项，含两个反例 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过**，零失败/错误 |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| IT 合计 | **109 项：108 通过、0 失败、0 错误、1 跳过** |

原 17 + 11 专项、本轮 15 专项和其它 65 项必测 IT 分开计数；定向与最终运行不相加。跳过 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，因 T109_REAL_AI 未启用，不计通过。

实际最终命令如下，凭据仅由既有入口载入进程环境：

```powershell
. ./backend/target/t160-test-env.ps1
$env:T109_REAL_AI='false'
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,OnsiteNotificationAndRetryMySqlIT#audit*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify
```

[最终运行元数据](backend/target/t171-final-run.json)及结构化证据核对 **47 份安全 XML + 8 份 IT XML** 均在本轮最终命令开始后写入，不混入旧探针 XML。原撤权 22 次真实 MySQL 等待及通知双向互斥复跑通过；通知撤权先行场景同时打印通用辅助标签与业务标签，不能把它们计为两次等待。新反例邮件暂停不计为数据库等待。

首次 Maven 因工作区外现有 `.m2/repository/.locks` 写权限受阻，**未进入测试**，保留 [失败日志](backend/target/t171-focused-lock-failure.log)及对应运行元数据。随后经执行端权限机制执行同一既有测试，没有自动审批拒绝遗留。进入测试后的定向与最终运行均无失败；T168 原反例和失败证据保持原样。

测试复用既有工程、it profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1 和既有测试 bucket；启动/清表使用既有库名保护，场景及取证另核对精确库名。没有创建数据库、测试工程、venv、沙箱或隔离环境，没有部署服务或重启容器。

### 6. 开发库只读及历史登记

[前态](backend/target/t171-dev-before.json)在改源码和跑测试前采集；[后态](backend/target/t171-dev-after.json)在测试结束后采集，窗口 **01:56:31.4467319 → 02:13:55.7188069 +08:00**。

- MySQL CLI 显式 READ ONLY 一致性事务，实际 `transaction_read_only=1`；开发库没有经 Spring/Flyway 接入。
- **53 张业务表、653 列**，逐表行数及全字段逐行 SHA-256 汇总 **53/53 一致**。前后总摘要均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`。
- 5 行历史异常的引用和全字段摘要均不变，仍为 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7。
- [只读元数据](backend/target/t171-dev-metadata.json)确认含 Flyway 为 **V29、54 表、663 列**，无 session_version。原摘要中的字符串 MAX(version)=9 保留，实际版本按数值 MAX 核为 29。
- 无有效角色且仍有未撤销未过期 Refresh 的账号为 **0**；失效组织相关市集为 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED。只登记，没有历史修复 UPDATE 或补跑级联。

没有自动停止报名、撤公开、改参加决定、释放摊位或停止经营。正式 DEC-2C-04/05 未变。摘要结论限于窗口前后可观察状态相同，不扩大为排除第三方瞬时修改后完全还原的证明。

### 7. 执行自检及交接结论

**执行自检：通过，当前验证范围未留下 T168-REV-01 未修复项。步骤 2 审查结论尚未产生。**

源码最终与执行前比对仅上述两文件变化；9 项保护文件全部未变，原 `remediation-log.md` 全文哈希未变。逐行补丁、最终源码哈希、两个反例及原六反例结果、合法权限矩阵、实际回归和开发库比对均已交付，供步骤 2 重新核查。

包 4 不据步骤 1 自检关闭。未运行前端/live、外部真实 AI、外部邮件服务商或生产容量验证。

## 二、agent 自己加的

没有新增产品功能或扩大业务修复范围。两个反例和三项边界测试均用于落实本提示词要求。

为使本轮增量及验收可复核，在既有 backend/target 添加执行前哈希、运行脚本/元数据、逐行补丁及验签、结构化证据采集器、开发库只读前后态与元数据。它们是本轮取证产物，不是新工程、数据库、环境或治理机制。

辅助取证曾有两处错误：首次读取 Git 状态使用默认编码而解码失败；补丁生成器初次复原测试文件时多出一空行，未通过旧哈希校验。分别改为显式 UTF-8、修正复原空行后取得校验通过；均未修改产品规则、测试预期或业务数据。没有实施提示词以外的业务变更。
