# T168：撤权级联 REV-01、REV-02 补修与验收

日期：2026-12-11（Asia/Shanghai）。**结果：两项阻断缺陷修复完成，GPT 非独立审查通过；包 4 在本次指定验收范围内关闭。**

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。派发要求执行 max、审查 max，不将派发值当作运行端证明。

## 一、提示词要求的

### 1. 接续 T167 与范围归属

先检查 `git status`、`git diff` 和相关文件。T168 开始时有 181 个 tracked 差异、181 个 untracked 项；HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`。累积的 `git diff HEAD` 不能当成本轮增量。

T167 已留下输入哈希、开发库前态，以及 **4 个生产文件的补修初稿**：通知 Mapper Java/XML、NoticeServiceImpl、NotificationDeliveryService。T168 接手哈希与 T167 接手续跑清单一致，直接沿用，没有推倒重写。T167 没有留下已通过的测试结果或完成报告；原始取证保留。依据见 [T167 输入](backend/target/t167-input.json)、[T167 接手输入](backend/target/t167-resume-input.json)、[T168 输入](backend/target/t168-input.json)。

联合 T167 的源码补修范围为 **5 个既有文件修改、1 个新增、0 删除，共 6 文件（4 生产、2 测试）**；单独 T168 为 **1 个既有通知单测修改、1 个专项 IT 新增**，4 个生产初稿直接沿用。最终清单及哈希见 [结构化证据](backend/target/t168-evidence-summary.json)。哈希清单不是源码备份或完整文本 diff，也不代表整个工作区的前态。

未新增功能、生产 API、依赖、迁移或自动治理；未建立备份、分支、沙箱、数据库、隔离环境或测试工程；未部署候选服务、重启容器或执行 Git 写操作。正式 docs/01、docs/02、pom 及 T163/T165 四份报告的 7 项保护哈希均未变。

### 2. REV-01：正式现场来源与收件恢复

[NotificationMapper.xml](backend/src/main/resources/mapper/notice/NotificationMapper.xml) 按完整生产格式解析，避免把动作段当引用：

| 生产来源 | 对象及保留路径 |
|---|---|
| `ONSITE:BOOTH:{onsiteRef}:v{version}` | 第三段 onsiteRef，分配通知 |
| `ONSITE:BOOTH_ADJUST:{onsiteRef}:v{version}` | 第三段 onsiteRef，调整通知 |
| `ONSITE:ENTRY:{onsiteRef}:{12位键哈希}` | 第三段 onsiteRef，补齐 PRE_EVENT_ENTRY_REMINDER 的现场 JOIN |
| `ONSITE:DUE:{rectificationRef}:{12位键哈希}` | 第三段 rectificationRef，经整改单关联现场 |
| `ONSITE:{rectificationRef}:TODO/REVIEW:{version}` | 第二段 rectificationRef，保留普通整改与复查 |
| `HOST:ONSITE:{rectificationRef}:{version}`、`HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}` | 第三段引用，保留主办方整改／到场提醒 |

创建、邮件结果写回，以及撤权时的通知选取、父范围收集继续共用治理投影。保留解析失败保护和真实归属不匹配拒绝；没有把空范围解释为平台事项。商户通知原 organizer_id/market_id 仍为空，治理组织／场次只读推导，不统一填收件范围。

实测均由正式 HTTP 分配、调整、入场提醒和整改催办生成，没有 SQL 补造通知结果：**四类各 1 条，4/4 落库且商户收件箱可见**。普通整改初发、复查、HOST 整改提交和 HOST 到场提醒也通过；无效来源及跨租户归属仍拒绝。

### 3. REV-02：重试发送与持锁事务分离

[NoticeServiceImpl.retryEmail](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java) 使用 NOT_SUPPORTED 编排；所属通知域 [NotificationDeliveryService](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java) 分别提供 REQUIRES_NEW 的 prepareRetry 和 finishRetry。

1. 发送前短事务检查当前调用人的角色、成员和跟进可见性，取得通知及版本快照后提交。
2. SMTP 在事务外调用，不持通知锁或权限协调锁。
3. 结果短事务按 **协调锁→市集／组织父行→账号→通知** 顺序，重读当前责任、版本和跟进状态，原子记录渠道结果与必要审计。当前视图使用锁定读，避免返回发送前的一致性读快照。
4. 仅邮件成功、调用人仍可访问、通知仍 PENDING，且版本和 owner 均未变化时，才按既有重试语义完成为 EMAIL_RETRIED。期间的已读、确认、人工完成或交接不会被旧快照覆盖；失败也不覆盖人工完成或交接结果。
5. 结果事务提交后，再决定调用人能否读取响应。失权时返回中性 404，已提交的渠道记录和审计不随响应拒绝回滚。没有直接套用首次发送的 finish，没有将通知搬回原业务事务。

暂停正式邮件入口期间，成员撤销及单场授权撤销均在释放邮件前完成，暂停点无活动数据库事务。发送完成后保持管理员承接及 PENDING。另验证正常成功重试完成跟进、邮件期间已读／确认、人工联系完成、跨组织及非跟进角色发送前拒绝。渠道尝试数按实际调用增加，邮件受理不冒充收件人已读或确认。

### 4. 三项审查场景及原六反例

[OnsiteNotificationAndRetryMySqlIT](backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java) 固化三项审查场景并补充边界，共 **10/10**。原六个报名责任、迟到创建、取消历史、幂等重放反例仍在既有补修套件中，**6/6**。

| 验证 | 本次结果及原始日志标签 |
|---|---|
| 场景 1：分配／调整／入场 | PASS，三条正式通知及商户收件存在，official-booth-adjust-entry |
| 场景 2：整改催办 | PASS，催办、普通整改、复查收件及 HOST 提交通知存在，official-due-and-ordinary-host |
| 场景 3：慢重试与撤成员 | PASS，事务外发送、邮件释放前撤权完成、渠道事实提交、管理员承接保持，slow-retry-member-revocation |
| 邮件成功、无并发变更 | PASS，RESOLVED / EMAIL_RETRIED，仍未读、未确认 |
| 邮件期间已读、确认、人工完成 | PASS，版本、新状态、人工渠道／备注／操作人保留 |
| 邮件成功但单场授权已撤 | PASS，渠道 SENT、尝试数增加，承接责任保持 PENDING；失权调用人读取返回 404 |
| 发送前权限、错误来源及租户 | PASS，跨组织／非跟进角色不发送；无效来源及归属不匹配拒绝 |

**三探针口径说明：**原 target 探针及旧失败日志未修改。移植的第三项保留“SMTP 无事务、撤权不能等待邮件”的核心断言；按本次明确的失权后读取要求，将其末尾无条件期待重试 200 改为期待 404，并额外核对渠道事实已提交。故 **3/3 指当前合同下的三项审查场景通过，不声称未修改的旧第三探针也会通过**；没有放宽持锁或撤权断言。

逐项结果、请求 ID、SQL 状态、XML 哈希及原六反例清单见 [结构化证据](backend/target/t168-evidence-summary.json)，原始输出见 [最终日志](backend/target/t168-final-validation.log)。三个场景是新 10 项的子集，原六反例是既有 11 项的子集，不重复累加。

### 5. 实际回归、失败记录与隔离

最终 **21:14:22 BUILD SUCCESS**，命令窗口 **20:56:57.9684199 → 21:14:22.7605520 +08:00**，见 [运行元数据](backend/target/t168-final-run.json)。

| 验证集 | 最终结果 |
|---|---|
| 安全／单元／契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| 原撤权专项 | **17/17** |
| 既有补修专项 | **11/11**，包含原六反例 6/6 |
| 本轮现场通知／重试专项 | **10/10**，包含三项审查场景 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过**，0 失败、0 错误 |
| Slice3／Slice4／Slice5 Runtime | **14/14、16/16、11/11** |

IT 合计 **104 项：103 通过、0 失败、0 错误、1 跳过**，即 17 原专项 + 11 既有补修 + 10 本轮专项 + 65 其它必测通过。跳过 livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection，T109_REAL_AI 未启用，不计通过。采集器按本轮开始时间核对 47 个安全套件及 8 个指定 IT XML 的新鲜度，排除旧审查失败 XML，未以旧报告代替本轮结果。

```powershell
. ./backend/target/t160-test-env.ps1
$env:T109_REAL_AI='false'
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,OnsiteNotificationAndRetryMySqlIT#audit*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify
```

使用既有 it profile、随机端口真实 Java HTTP、127.0.0.1:13306/food_market_platform_test、Redis DB 1 和 food-market-platform-test bucket。启动前由 IsolatedTestDatabaseGuard 校验，清表前再次强制检查精确测试库名，正式流程测试逐场景也核验库名。开发库没有由 Spring/Flyway 接入；凭据只由既有入口载入进程。

**首轮失败保留：**[t168-focused-1.log](backend/target/t168-focused-1.log) 为通知单测 4/4、本轮 IT 9 通过／1 失败。失败是新增负向用例误反射不存在的 Fixture.orgBId()，未进入跨租户业务断言；改为按现有管理员成员关系查询组织 ID，没有改业务门禁或降低预期。修正后的完整回归取得 10/10；首轮日志及 T163/T165 原探针、失败日志均保留并校验哈希。

SMTP 暂停验证正式邮件入口的事务及锁边界；成功并发分支注入邮件受理结果以验证写回语义，不冒充外部真实服务商。安全集另包含本地真实 TCP SMTP。原会话／关系并发、审计失败回滚、通知故障不回滚主事实等既有专项均在本轮重新通过。

### 6. 开发库只读与历史零变动

[前态](backend/target/t168-dev-before.json) → [后态](backend/target/t168-dev-after.json) 窗口为 **20:51:08.3053312 → 21:27:23.2425417 +08:00**；前态在修改测试和实跑前取得，亦与 T167 已保存的前态相同。

- MySQL CLI 显式 READ ONLY 一致性事务，实际 transaction_read_only=1，MySQL 8.4.11。
- **53 张业务表、653 列，逐表行数和全字段逐行 SHA-256 汇总 53/53 相同**；前后总摘要均为 C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B。
- [数值元数据](backend/target/t168-dev-metadata.json) 核实含 Flyway 为 **V29、54 表、663 列**，无 session_version。原摘要脚本字符串 MAX(version)=9 的记录保留，不能将其当作 V9。
- 无有效角色且持未撤销未过期 Refresh 的账号仍为 **0**。失效组织相关市集仍为 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED。只登记，未执行修复 UPDATE 或补跑历史级联。
- 5 行 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7 异常引用和全部字段摘要未变：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

摘要结论限于窗口前后可观察数据相同，不声称排除第三方修改后完全还原的瞬时变化。DEC-2C-04/05 未修改，没有自动改变报名、参加决定、现场经营、摊位或公开状态。

### 7. 审查结论与验收

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。

**审查结论：通过。**源码复核和本次实际验证未留下 REV-01、REV-02 范围内的阻断项，包 4 按 T168 指定验收范围关闭。本结论不等于 Gemini 独立审查通过，也不扩大为任意全系统交错或生产容量证明。

| 验收项 | 结论 |
|---|---|
| REV-01 与四类正式通知收件 | **PASS**，4/4，普通整改／复查及 HOST 保留 |
| REV-02、慢重试期间撤权、权限和版本变化 | **PASS**，无持锁 SMTP，渠道事实和新业务事实分别处理 |
| 三审查场景及原六反例 | **PASS**，3/3 与 6/6；第三场景读取合同调整已如实说明 |
| 安全及相关 IT | **PASS（必测范围）**，149 安全 + 103 必测 IT；另 1 可选 AI 跳过 |
| 历史数据与异常行 | **PASS**，53/53 摘要及 5 行异常一致，0/20 只登记 |
| 规则、范围及留档 | **PASS**，保护哈希一致；remediation-log.md 末尾纯追加 T168 结果及审查意见，旧前缀验签见 [追加验证](backend/target/t168-append-verification.json) |

未重跑前端/live、全部其它 IT、外部真实 AI、外部邮件服务商或生产容量；固定角色协调锁的吞吐限制仍在，不作容量验收结论。

## 二、agent 自己加的

没有新增产品功能或扩展修复范围。为落实本次要求，在三审查场景上增加 7 项验收用例：成功重试、读取／确认版本变化、人工完成、单场撤权后的成功邮件事实、发送前权限拒绝、错误来源／租户、HOST 到场来源。同步了既有单测的依赖构造及越权验证，未改其拒绝合同。

新增输入哈希、原证据保留哈希、测试汇总、只读元数据与日志追加验签产物均在既有 backend/target，用于留档；未建设通用通知平台、队列、重试调度、历史补扫或新环境。
