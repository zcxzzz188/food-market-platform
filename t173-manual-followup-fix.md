# T173 第 1 步：人工跟进撤权互斥补修

日期：2026-12-12（Asia/Shanghai）。**补修完成，执行自检通过；步骤 2 对抗性审查待执行，包 4 暂不关闭。**

实际执行模型及实际生效推理档位：执行端未提供，无法核验。本报告不将任务派发值作为运行证明，也不代作步骤 2 审查结论。

## 一、提示词要求的

### 1. 补修与文件范围

依据 T172 评估补齐 T171-REV-01。仅修改 **3 个既有文件，0 新增、0 删除（2 生产、1 测试）**：

| 文件 | 实际补修 |
|---|---|
| [NoticeServiceImpl.java](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L209) | `recordFollowup` 的首个数据库动作改为经 Spring 服务代理调用 `delivery.prepareFollowup`；角色解析随后才发生。原事项判权、版本检查、UPDATE、必要审计和结果读取仍在该人工事务内。 |
| [NotificationDeliveryService.java](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L90) | 新增窄的 `MANDATORY` 准备方法，仅复用 `serialize()` 和 `lockCurrent()`；协调锁→市集 S→组织 S→调用人/责任账号 S→通知行锁。方法返回不提交、不释放锁，不调用 SMTP。 |
| [OnsiteNotificationAndRetryMySqlIT.java](backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java#L264) | 保留原 15 项，增加人工/撤权两个顺序、必要审计故障回滚及 MANDATORY 代理约束、授权期限两种前置，共 **19 项**。 |

没有调用 `prepareRetry` 代替人工准备，没有独立提交准备事务；没有改隔离级别、SQL 授权条件或仅靠再次普通读/版本检查补窗。角色与权限读取在协调锁取得之后，协调锁覆盖判权、更新、必要审计和结果读取直到人工事务提交。

沿用原真实来源治理、owner/creator 保护及管理员分支。NotificationMapper Java/XML、RevocationCascadeMapper、正式 HTTP 接口、邮件两阶段协议及单测文件均未改。现有通知单测构造无需调整，实跑仍通过。

输入见 [t173-input.json](backend/target/t173-input.json)：2026-12-12T03:11:32.902978+08:00，HEAD `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`；开始时 181 个 tracked 差异、188 个 untracked 项，均为既有状态。最终 **385 个 backend/src 文件中仅上述 3 个变化**，13 项保护文件未变。源码逐行补丁见 [t173-owned-change.patch](backend/target/t173-owned-change.patch)；生成时在内存逆向恢复 3 份执行前原文，字节 SHA-256 全部匹配输入，见 [差异验签](backend/target/t173-diff-verification.json)。未写源码备份，累计 `git diff HEAD` 不作为本轮增量。

### 2. 两个执行顺序与事务证据

| 场景 | 本次最终回归实际结果 |
|---|---|
| 撤权先提交 | 人工 HTTP 在 `prepareFollowup` 取得协调锁前暂停；正式撤现场授权 200，独立读取现场已 404，通知为管理员承接的 PENDING/version=1。放行后人工 **404 / 404001**；owner、版本、完整通知事实及目标审计数量不变，未新增 NOTICE_FOLLOWUP_RESOLVED。[T173-revocation-first](backend/target/t173-final.log#L293) |
| 人工先行 | 在人工准备已经返回、角色判权/UPDATE/必要审计已执行、结果读取尚未完成时暂停。独立连接仍见未提交前的 PENDING 和零完成审计。正式撤权在 `performance_schema.data_lock_waits` 中真实等待 **business_role**；放行后人工 **200** 提交，再撤权 **200**。最终保留 RESOLVED/MANUAL_CONTACT、原 owner、工作人员完成人、原备注及 version+1，完成审计恰好 1 条；现场授权已结束，报名授权保留。[T173-manual-first](backend/target/t173-final.log#L307) |
| 审计失败与传播 | 仅在既有测试库注入必要审计失败：人工实际 **503**，通知全字段快照及目标审计数量完全回滚；移除故障后同一合法动作 200。无外层事务直接调用准备方法由实际 Spring 代理抛 IllegalTransactionStateException，证实 MANDATORY；未悄悄建立独立准备事务。[T173-required-audit-rollback](backend/target/t173-final.log#L309) |

新增 **1 次真实 MySQL 等待**是人工先行证据。撤权先行用 latch 保证撤权先提交，没有将 latch 计作数据库锁等待。人工先行暂停点位于 UPDATE/必要审计之后，因而也验证了准备方法返回后协调锁仍被整个写事务持有。

原 target 审查探针及失败日志完整保留；没有照搬“人工已持协调锁仍同步等待撤权先返回”的旧暂停位置。当前正式用例保持撤权先行的 **404 与状态不变**断言，人工先行另按合法提交顺序期待 200，没有将原失败断言改成无条件成功。

### 3. 共用权限、邮件与回归

最终运行：**2026-12-12T03:17:50.4984565+08:00 → 2026-12-12T03:25:44.1803063+08:00，BUILD SUCCESS**。证据：[完整日志](backend/target/t173-final.log)、[运行元数据](backend/target/t173-final-run.json)、[结构化汇总](backend/target/t173-evidence-summary.json)。47 份安全 XML、8 份指定 IT XML 全部按本次开始时间检查新鲜度，未混入旧报告或 XML 环境属性。

| 验证集 | 本次最终实跑 |
|---|---|
| 安全/单元/契约，47 套 | **149/149**，零失败、错误、跳过 |
| 原撤权专项 | **17/17** |
| 既有通知补修专项 | **11/11**，原六反例 6/6 是子集 |
| 现场通知/重试/人工专项 | **19/19**，原 15 项及新增 4 项全部通过 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过** |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| IT 总计 | **113 项：112 通过、0 失败、0 错误、1 跳过**；17+11+19 专项与 65 其它必测通过分开统计 |

原两个邮件反例 **2/2** 仍是 19 项的子集：发送前失权 404、无邮件调用/渠道增量；发送期间失权仍提交渠道事实并保留管理员承接、新版本，再返回 404。权限矩阵覆盖双授权、仅现场、仅报名、仅当前审单指派；列表/对象查询/重试/人工跟进、owner/creator 旁路、期限、组织/场次隔离及管理员/商户收件保持。新增期限用例对 EXPIRED/FUTURE 均拒绝，未增加邮件尝试。

邮件网络仍在事务外；慢邮件期间撤权可完成，读取/确认、人工完成和交接等新事实不被邮件旧快照覆盖。原审计原子性、通知失败不回滚主事实、会话与授权竞态也在既有专项重新通过。邮件受理注入仅验证并发结果写回，不作为外部邮件服务商验收。

本轮定向先取得通知单测 **4/4**、新增 IT **4/4**（[定向日志](backend/target/t173-focused-3.log)），不再加到最终统计。最终实际命令：

```powershell
& ./backend/target/t173-run.ps1 -Stage final
# 脚本载入既有测试环境，凭据仅在进程使用，T109_REAL_AI=false。
# mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,OnsiteNotificationAndRetryMySqlIT#audit*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify
```

跳过项为 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，不计通过。全部写测试复用既有工程、it profile、随机端口 HTTP、127.0.0.1:13306/food_market_platform_test、Redis DB 1 和既有测试 bucket；保留启动/清表库名防呆，证据输出另核对精确测试库。未另建库或环境。

### 4. 本轮失败记录

- `t173-focused.log`：既有工作区外 .m2 锁文件写权限受阻，未进入测试；后续经执行端权限机制运行，无自动审批拒绝遗留。
- `t173-focused-resumed.log`：新增测试两处将 long 计数赋给 int，编译失败；改用 long，仅测试变动。
- `t173-focused-2.log`：通知单测 4/4；新增 IT **1 通过、3 错误**。spy 对 MANDATORY 方法的设置本身未处于事务，后续出现未完成 stubbing；另一个用例在撤权后用“当前授权”查询取不到原引用。改为在事务中设置 spy，并在撤权前保存引用。详见 [当轮结果](backend/target/t173-focused-2-results.json)。
- `t173-focused-3.log` 和最终运行通过后，上述编译/调度错误、旧 T171 业务失败及历轮失败记录仍保留。没有放宽 404、状态不变或真实 MySQL 等待断言；两个生产文件自初次补修后未再修改。

### 5. 开发库、历史与边界

开发库仅用既有 CLI 的显式 READ ONLY 一致性事务取证，未由 Spring/Flyway 接入。窗口 **2026-12-12T03:11:38.1040558+08:00 → 2026-12-12T03:27:27.9985146+08:00**；53 张业务表、653 列逐表行数与全字段摘要 **53/53 相同**，总 SHA-256 均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`；5 行异常引用及全字段摘要相同。

证据：[前态](backend/target/t173-dev-before.json)、[后态](backend/target/t173-dev-after.json)、[数值元数据](backend/target/t173-dev-metadata.json)。元数据确认 V29、54 表、663 列、无 session_version；无有效角色且仍有有效 Refresh 的账号 0，失效组织相关市集 20（10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED，10 条 STARTED/STOPPED/UNPUBLISHED），只登记。原摘要脚本字符串 MAX(version)=9 的旧算法字段保留，实际版本按数值 MAX 核为 29。

五行 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7 异常未动：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

摘要只证明窗口前后可观察数据相同，不排除外部瞬时修改后完全还原。未补跑历史级联、修复异常行、自动停招/撤公开、改参加决定、释放摊位或停业；正式 DEC-2C-04/05 未改。没有新增表、迁移、依赖、Controller、API、前端功能、测试工程、venv、沙箱或数据库，没有备份、分支、Git 写操作、部署或容器重启。

### 6. 执行自检及后续审查状态

**步骤 1 执行自检：通过；本轮未留下已知的 T171-REV-01 阻断。步骤 2 尚未执行，不宣告包 4 关闭，也不将本执行自检写成独立审查通过。** 后续应独立核对本轮补丁、协调锁取得时机、MANDATORY 代理传播、持锁到提交证据和实际回归。

`remediation-log.md` 末尾仅追加 T173 第 1 步，原 680993 字节完整保留；验签见 [t173-append-verification.json](backend/target/t173-append-verification.json)。未验证前端/live、全部其它 IT、外部真实 AI、外部邮件提供商或生产容量，有限交错不作为任意全系统交错证明。

## 二、agent 自己加的

没有新增产品功能或偏离修复范围。四项新增 IT 均对应提示词要求：两个顺序、审计回滚/事务传播，以及期限边界；无需修改额外生产文件或单测。

target 内输入哈希、逐行补丁和逆向验签、运行脚本/日志、XML 汇总、开发库只读取证及追加验签仅用于本轮验证留档，不是新机制、工程或环境。原 target 探针与失败日志未修改。
