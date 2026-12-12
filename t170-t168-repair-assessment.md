# T170：T168 事项权限缺口评估与补修档位建议

日期：2026-12-12（Asia/Shanghai）。性质：只读评估，未实施补修。

**结论：T168-REV-01 成立，维持 P2 / OWNED_DEFECT；两个反例是同一项调用人事项权限缺口。建议补修推理强度：`high`。修复并验收前，包 4 仍不关闭。**

实际执行模型及实际生效推理档位：执行端未提供，无法核验。本报告只给出后续补修建议，不将建议当作当前运行参数。

## 一、提示词要求的

### 1. 核对依据与当前状态

已核对根目录的 [T168 审查报告](t168-revocation-cascade-review.md)、[T168 执行报告](t168-revocation-cascade-fix.md)、[审查留档](remediation-log.md#L4752)，以及下述当前实现、探针源码、原始日志和首批结果摘要。以 T168 后续审查的“不通过”结论作为包 4 当前状态；执行报告中的先前关闭记录保持原样。

先检查了 Git 状态、diff 统计及相关文件现状。HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`，现有 181 个 tracked 差异（141 修改、40 删除）、184 个 untracked 项。该累积差异不代表本任务改动。指定 T170 报告此前不存在，本轮仅新增本报告。

以下 7 个关键文件与 `backend/target/t168-review-input.json` 中对应哈希 **7/7 一致**：NotificationMapper Java/XML、NotificationDeliveryService、NoticeServiceImpl、OnsiteServiceImpl、OnsiteNotificationAndRetryMySqlIT、RevocationNotificationMySqlIT。它们支持“相关实现仍是被审查版本”的判断，不构成整个工作区未变的证明。

本次未运行测试或连接数据库。下文反例结果均来自 T168 留存证据；当前代码静态核对与既有动态证据相符，不冒充本次动态复现。

### 2. 缺陷是否成立：成立

正式规则要求工作人员在“组织、活动、事项、有效期”的交集内工作，见 [docs/01 第49行](docs/01-产品需求与业务规则.md#L49)。当前现场对象读取明确要求 `ONSITE_OPERATION_ASSIST`，见 [OnsiteServiceImpl.java 第574–579行](backend/src/main/java/com/zcx/service/onsite/impl/OnsiteServiceImpl.java#L574)。通知跟进路径却只要求同组织、同场仍有授权或审单指派，未限定为现场事项。

| 代码位置 | 核对结果与含义 |
|---|---|
| [NotificationMapper.xml 第193–251行](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L193) | `followupScopeFilter` 的授权分支在第219–235行检查成员、场次、当前标志和有效期，没有 `authorization_scope_code` 条件；第237–250行另允许当前审单指派，没有将其限定为报名事项。因此剩余报名授权足以读取现场跟进对象。 |
| [NotificationDeliveryService.java 第90–100行](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L90) | `prepareRetry` 先解析调用人角色/组织，再调用 `selectFollowupByRefForUpdate`。该查询使用上述共用筛选，故发送前仍可误放行。 |
| [同文件 第103–131行](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L103) | `finishRetry` 记录渠道事实后，通过 `selectFollowupViewForRetry` 判断返回可见性；该查询再次使用同一宽松筛选。角色和成员尚有效、仅现场事项已撤时，仍会返回详情。 |
| [同文件 第152–166行](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L152) | `followupAccess/remainingAccess` 确认角色与组织，不能替代对象对应事项权限的核验。 |
| [同文件 第200–223行](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L200) | `currentOwner` 已通过 `authorizationScope` 区分报名/现场事项，但核验的是 owner，并未修补调用人的共用查询。owner 正确交接后，调用人仍可越权。 |
| [NoticeServiceImpl.java 第195–205行](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L195) | SMTP 已在短事务之间执行。结果事务提交后，只有 `completed.view()==null` 才返回404；当前错误在于共用查询没有产生这个拒绝结果。无需重做邮件事务拆分。 |

不能仅按 `notification_type_code='TODO_REVIEW_REMINDER'` 判定报名事项：两个反例的现场到场通知也使用此类型，必须结合稳定业务来源 `HOST:ONSITE:…:ATTENDANCE:…` 和真实治理归属识别。现有来源解析及治理 JOIN 见 [NotificationMapper.xml 第6–39行](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L6)。

### 3. 两个反例的复现路径与证据

共同前置：沿用既有隔离测试夹具，工作人员具有同组织、同场的 `APPLICATION_REVIEW_ASSIST` 与 `ONSITE_OPERATION_ASSIST`；经正式现场签到 HTTP 操作提交 `MANUAL_MISSING`，产生给管理员的 `TODO_REVIEW_REMINDER`，来源为 `HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}`。不是 SQL 伪造通知结果。

**反例 A：发送前已经失去现场权限。**

1. 管理员经 `POST /api/v1/markets/{marketRef}/authorizations/{onsiteAuthorizationRef}/revoke` 正式撤销现场授权，返回200；报名审核协助仍有效。
2. 原工作人员 `GET /api/v1/onsite-participations/{onsiteRef}` 已返回404，现场通知 owner 已是管理员。
3. 同一工作人员调用 `POST /api/v1/notifications/{notificationRef}/retry-email`。
4. 预期404、不调用邮件入口、不增加渠道尝试；留存实测却为 **200，EMAIL attemptCount 1→2**，并返回现场通知详情。

探针：[T168ReviewMySqlIT.java 第169–189行](backend/target/T168ReviewMySqlIT.java#L169)，方法 `reviewRetryCannotUseUnrelatedRemainingAuthorizationForOnsiteFollowup`。原始证据：[t168-review-probes.log 第135行](backend/target/t168-review-probes.log#L135)，请求 ID `req_09d1c3716297509bf5b162d2143eb335`。该例无收件邮箱，渠道为 FAILED，不能说真实邮件已发送；越权调用及渠道写入已经成立。

**反例 B：发送期间失去现场权限。**

1. 相同前置下，工作人员在仍具现场权限时开始重试；探针用 latch 暂停事务外邮件入口。
2. 邮件暂停期间，管理员正式撤销现场授权，返回200；保留报名授权。现场对象读取404，通知已交接管理员。
3. 放行邮件，注入受理成功结果，执行真实结果写回。
4. 预期渠道尝试事实独立提交、交接及 PENDING/version 保持，随后向旧调用人返回404；留存实测渠道尝试 **+1**、责任及版本保持，但响应仍为 **200**，泄露现场摘要、动作路径、收件账号及渠道结果。

探针：[T168ReviewMySqlIT.java 第192–213行](backend/target/T168ReviewMySqlIT.java#L192)，方法 `reviewSlowOnsiteRetryCannotReadResultAfterLosingItsSpecificScope`。原始证据：[同日志 第284行](backend/target/t168-review-probes.log#L284)，请求 ID `req_dfd79226c794ef94d698eff541931eef`。SENT 是探针注入的受理结果，不是外部邮件服务商验收。

两项失败消息亦保存在 [t168-review-probes-first-results.json](backend/target/t168-review-probes-first-results.json)，分别为“预期404实际200，预期尝试数1实际2”和“失去现场事项后仍返回200”。没有依据否定原审查项。证据证明同组织同场的事项隔离失败，不扩大为跨租户泄露、新死锁或旧 owner 回写。

### 4. 补修范围、逻辑与风险

**最小完整方向：在通知域统一补齐调用人的来源对应事项权限，供发送前、结果读取及共用跟进入口使用；保留既有事务、锁序和责任交接。**

| 文件 | 建议改动或复核 |
|---|---|
| `backend/src/main/resources/mapper/notice/NotificationMapper.xml` | 必改。共用跟进筛选使用真实来源解析的治理组织/场次与所需事项；现场类限定 `ONSITE_OPERATION_ASSIST`，报名类限定 `APPLICATION_REVIEW_ASSIST`；当前审单指派仅能支持相应报名事项，不能放行现场通知。复用现有解析片段，不按标题或动作路径猜权限。同步覆盖四个引用该筛选的查询。 |
| `backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java` | 必改。将两个反例固化到既有正式 IT，保持404、发送前零尝试增量、发送中既成渠道事实提交及交接/版本保持等断言；保留 target 原探针和旧失败证据。无需另建测试工程。 |
| `backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java` | 若需要把现有 `authorizationScope` 规则提供给调用人判定，可小范围同步。保留 prepare/finish 两阶段重新判权、结果事务提交后再404；不要只修 owner 判定。若 SQL 共用投影已完整表达规则，则不必为了改动而改 Java。 |
| `backend/src/main/java/com/zcx/mapper/notice/NotificationMapper.java` | 仅当上述实现确需增加查询参数或方法时同步；逐行列表筛选仍须在 SQL 分页前完成，不能靠 Service 分页后剔除。 |
| `backend/src/test/java/com/zcx/service/notice/impl/NoticeReachAndMailChannelTest.java` | 如相关 SQL/接口断言受影响，同步或增加精简验证；真实权限隔离仍以 MySQL/HTTP IT 为准，不能以字符串断言代替。 |

预计主要改动为 **1 个生产 XML + 1 个既有 IT**；需要复用事项判定或适配接口/单测时再扩至上述文件。这是范围估算，不是已完成清单。NoticeServiceImpl、RevocationNotificationMySqlIT 及撤权编排需要回归核对，当前无证据要求必改。无需新增表、迁移、依赖、Controller、管理 API、会话机制或前端功能。

必须连带核对的调用链：共用片段用于 `listFollowups`、`selectFollowupByRefForUpdate`、`selectFollowupViewByRef`、`selectFollowupViewForRetry`，见 [NotificationMapper.xml 第398–461行](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L398)。Java 侧涉及 [NoticeServiceImpl 第176–233行](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L176) 的列表、重试和人工完成，以及 prepare/finishRetry。列表和人工跟进具有相同静态放行条件，应一并验证；本次没有动态复现它们，不能把它们另计为已证实缺陷。

主要风险与边界：

- **旁路放行。** 不能只给 `market_authorization` 增加事项条件而保留审单指派无条件放行。现有 owner/creator 分支（XML 第195–196行）也须核对是否能绕过当前事项核验；保留合法责任人和管理员能力，不能简单删除所有分支。
- **治理范围与收件范围。** 商户报名决定通知的收件组织/场次可以为空，治理范围须从真实来源解析。不要为便于授权统一填收件字段，或误伤商户原收件箱、平台认证责任和组织管理员治理。
- **两个阶段的不同拒绝语义。** 发送前失权应404且不触发邮件/渠道写入；发送中失权仍提交已发生的渠道事实与必要审计，再404。不能在结果事务内抛拒绝导致整笔渠道事实回滚。
- **并发与新事实。** 保留现有协调锁→父行→账号→通知的顺序、SMTP 事务外和锁定当前读；不覆盖新 owner、版本、确认、人工完成，不引入来源联表的反向写锁。
- **合法权限保留。** 双授权、仅现场、仅报名、仅当前审单指派要分别验收；报名指派不能取代现场授权，组织/活动/有效期边界继续生效。未知来源不能为了通过测试被默认解释成现场或平台事项。

建议验收面：两个原反例转绿；工作人员具现场权限时合法重试；仅报名授权或仅审单指派不能读/重试/人工完成现场跟进；跟进列表不含越权现场对象；合法报名审核跟进、组织管理员治理、跨组织/场次隔离及商户收件保持。保留四类正式现场通知收件、原三场景与六反例、慢 SMTP 期间撤权、成功重试、已读/确认/人工完成、快照交错、必要审计回滚等现有验证。

补修后使用既有测试工程与既有测试库运行受影响 IT，再按包 4 既有口径执行安全集及相关回归。T168 留存基线为安全149通过、必测IT103通过及1项可选AI跳过，这些数字不是 T170 新跑结果，也不能代替补修后验收。历史数据继续只读登记，不补跑级联，不修复5行异常；DEC-2C-04/05 不需修改。

### 5. 建议档位：high

本次属于**中高难度、范围明确的授权补修**，建议 `high`。

理由：根因已经定位为一段共用查询缺少事项隔离，有两个确定反例，现有来源解析、治理范围、owner 校验及事务外发送机制可复用。预计改动集中在通知域，没有要求重新设计跨域事务、SMTP 阶段拆分或撤权锁协议。当前工作量和不确定性不足以要求 `xhigh/max`，不沿用 T164/T166 的旧建议。

`high` 主要用于完整追踪共用筛选的四个查询、所有 OR 分支、报名/现场来源映射，以及发送前/发送中失权的不同结果。再低一档 `medium` 的主要风险，是只补授权 scope 条件而漏掉审单指派或 owner/creator 旁路，或在结果拒绝时回滚渠道事实。仅靠两个反例转绿也不足以排除对列表、人工跟进和合法报名责任的误伤。

结论为后续补修档位建议，未执行修复或关闭包 4。

## 二、agent 自己加的

为确认留存审查仍适用于当前输入，额外做了上述7个关键文件的哈希比对，并追踪共用筛选的列表与人工跟进入口；没有增加产品功能或新的修复任务。列表/人工跟进及 owner/creator 旁路在本报告中列为补修复核范围，没有虚报为本次新增动态发现。

本轮仅新增指定评估报告；未修改代码、测试、配置、正式规则、既有报告或 remediation-log.md，未连接数据库、运行测试、安装依赖、建立环境或执行 Git 写操作。一次辅助哈希命令因 PowerShell foreach 管道语法失败，纠正后取得7/7比对结果；该过程未产生文件或业务写入。

验证限制：当前结论基于代码静态核对与 T168 留存动态证据；没有重新验证运行环境、开发库现态、外部邮件服务商或生产容量。
