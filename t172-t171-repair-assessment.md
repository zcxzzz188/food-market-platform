# T172：T171 人工跟进撤权缺陷评估与补修档位建议

日期：2026-12-12（Asia/Shanghai）。性质：只读评估。

**结论：T171-REV-01 成立，维持 P2 / OWNED_DEFECT；建议补修推理档位 `high`。审查建议方向成立，但协调锁必须覆盖人工判权、UPDATE、必要审计直至同一事务提交，不能只覆盖独立的准备事务。包 4 仍不关闭。**

实际执行模型及实际生效推理档位：执行端未提供，无法核验。本报告的 high 是补修建议，不是当前运行参数。

## 一、提示词要求的

### 1. 核对依据与验证边界

已核对 [T171 审查报告](t171-notification-scope-review.md)、[执行报告](t171-notification-scope-fix.md)、[审查留档](remediation-log.md#L4808)、现行调用链、撤权锁协议，以及探针源码、原始日志和 XML 失败消息。

当前 7 个关键源码文件与 `backend/target/t171-review-input.json` 对应哈希 **7/7 一致**：NoticeServiceImpl、NotificationDeliveryService、NotificationMapper.xml、RevocationCascadeService、RevocationCascadeMapper.xml、ScopeGuardImpl、OnsiteNotificationAndRetryMySqlIT。留存反例仍对应当前实现。

本轮未运行测试、连接数据库或修改源码。下文动态数字全部来自 T171 留存证据，不冒充 T172 新跑结果。HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`；现有 181 个 tracked 差异和 187 个 untracked 项为任务开始时已有状态，不能归为本轮变更。

### 2. 缺陷成立：代码与反例相互印证

正式规则要求工作人员仅在组织、活动、事项及有效期交集内操作，见 [docs/01 第49行](docs/01-产品需求与业务规则.md#L49)。T171 已补齐稳态的事项筛选，但人工写入口尚未加入撤权互斥。

| 代码证据 | 说明 |
|---|---|
| [NoticeServiceImpl.java:209](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L209)，第209–233行 | `recordFollowup` 在事务内先 `resolveFollowupScope`，随后锁定查询、resolveFollowup、必要审计及详情读取；开头没有撤权协调锁。 |
| [同文件:309](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java#L309)，第309–325行；[ScopeGuardImpl.java:63](backend/src/main/java/com/zcx/service/impl/ScopeGuardImpl.java#L63)，第63–74行 | 角色解析普通读取账号、当前角色及成员，先于对象锁定查询发生，可建立后续一致性读取使用的事务视图。 |
| [NotificationMapper.xml:232](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L232)，第232–265行；[同文件:423](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L423)，第423–459行 | 授权与审单指派位于 EXISTS 子查询；外层 `FOR UPDATE OF n` 锁通知行，不能据此声称授权读取也已按撤权协议互斥。 |
| [同文件:483](backend/src/main/resources/mapper/notice/NotificationMapper.xml#L483)，第483–493行 | 完成跟进只按通知 id/version 更新。当前反例已读到交接后的新 version=1，版本检查照样成功；通知乐观锁不等于当前权限检查。 |
| [MarketAuthorizationServiceImpl.java:170](backend/src/main/java/com/zcx/service/market/impl/MarketAuthorizationServiceImpl.java#L170)，第170–210行 | 正式撤授权先协调锁，再市集/组织父锁、账号/成员及授权行锁，撤销并交接责任。 |
| [RevocationCascadeMapper.xml:4](backend/src/main/resources/mapper/identity/RevocationCascadeMapper.xml#L4)；[RevocationCascadeService.java:161](backend/src/main/java/com/zcx/service/identity/RevocationCascadeService.java#L161) | 协调锁是现有 PLATFORM_ADMIN 固定角色行的 `FOR UPDATE`；撤权在同事务内锁定 PENDING 通知并交接。 |

**反例复现路径：**工作人员同时具报名与现场授权；正式现场 HTTP 生成 `HOST:ONSITE:{onsiteRef}:ATTENDANCE:{version}` 通知；工作人员发起人工跟进，在角色读取后、真实通知查询前暂停；管理员正式撤现场授权并提交，直接现场读取已404，通知已交管理员且为 PENDING/version=1；再放行真实 Mapper 查询和 UPDATE。

留存实测结果为：人工跟进 **200，应为404**；owner 保持管理员1，但通知变为 **RESOLVED / MANUAL_CONTACT / version=2**，followup_by_account_id 为已失去现场权限的工作人员3。编号均为测试夹具账号。错误是越权完成人工跟进，没有证据表明 owner 被写回旧人员。

证据：

- [T171ReviewMySqlIT.java:43](backend/target/T171ReviewMySqlIT.java#L43)，方法 `reviewManualFollowupRechecksSpecificScopeAfterRevocationCommits`。第49–57行的 spy 只暂停后沿原委托执行，没有替换查询结果；第63–74行依次断言撤权、现场读取及人工结果。
- [t171-review-probes-resumed.log:129](backend/target/t171-review-probes-resumed.log#L129)，请求 ID `req_0ab5e31d4a82c136f6662c464b367096`，记录交接前后字段及人工200。
- [探针 XML](backend/target/failsafe-reports/TEST-com.zcx.api.T171ReviewMySqlIT.xml)：2项中1通过、1失败、0错误；失败消息同时记录预期404实际200，以及 PENDING/version=1 被改为 RESOLVED/version=2。两个断言属于同一项缺陷。

代码与留存 MySQL/HTTP 行为一致，认可审查结论。没有把本例扩大为跨租户访问、新邮件持锁、死锁或开发库修改；本轮也未查询数据库的实时隔离级别。

### 3. 建议方向成立，最小完整修法应覆盖整个写事务

**首选：在现有通知域复用协调及对象准备逻辑，让人工跟进的整个写事务加入同一协议。**

1. 在人工入口的任何普通授权读取或通知锁之前，先取得现有协调锁。角色解析也须位于该锁之后，不能先建立授权快照再补锁。
2. 复用真实来源治理范围及现有顺序：**协调锁 → 市集共享锁 → 组织共享锁 → 调用人/责任账号锁 → 通知行锁**；随后执行对应事项筛选。
3. 判权、更新、必要审计及结果读取处于同一事务，协调锁持有至提交。撤权先提交时返回404，交接后的 PENDING/version、owner及审计不被越权完成；人工先提交时保留已经合法形成的完成人工事实。
4. 沿用当前 SQL 的事项隔离、owner/creator 保护、管理员治理及版本检查，无需重新设计通知来源解析或邮件两阶段协议。

可复用处是 [NotificationDeliveryService.java:93](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L93) 的“先协调、再判权”和 [lockCurrent:134](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L134)、[lockScope:180](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L180) 的父行/账号/通知顺序。NoticeServiceImpl 已持有该服务引用，可提供窄的**同事务写前准备入口**供人工调用，使用 MANDATORY 加入当前事务；必要时返回已锁定记录与当前权限上下文，避免重复读取。该入口应是 recordFollowup 的首个数据库动作，并通过现有 Spring 服务代理调用。

这比复制一套来源解析及锁序到 NoticeServiceImpl 更集中，也不需要新建服务、Mapper 方法或通用框架。另一种可接受组织方式，是把整个人工写用例放进现有通知域服务的一个完整事务；选择时以最少重复逻辑为准。

**不能直接把现有 `prepareRetry` 当成人工准备方法。** 它在 [第91行](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L91)使用 REQUIRES_NEW，返回后独立事务已提交并释放锁；若人工 UPDATE 仍在外层事务执行，两者之间会再次出现撤权窗口。只把协调锁包在新独立准备事务内，同样不完整。

也不建议仅改事务隔离级别、再次普通读取权限、追加通知版本检查，或在持通知锁之后给权限子查询补锁。这些做法没有统一完成当前判权与写入的互斥；后者还会引入“通知→授权/协调”与撤权相反的等待顺序。当前有证据支持复用既有协议，没有证据要求新增锁表、迁移或重做权限机制。

### 4. 预计改动文件及风险

| 文件 | 预计工作 |
|---|---|
| `backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java` | 必改人工入口，确保协调和对象准备先于授权快照；保持更新、必要审计及返回的原子性。 |
| `backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java` | 小范围复用现有私有协调/父行/账号/通知准备逻辑，提供同事务入口；不调用 SMTP，不把人工事务拆成准备提交后再写。 |
| `backend/src/test/java/com/zcx/api/OnsiteNotificationAndRetryMySqlIT.java` | 在既有工程固化人工与撤权的两个顺序及状态/版本/审计断言；保留原两个邮件反例与权限矩阵。 |
| `backend/src/test/java/com/zcx/service/notice/impl/NoticeReachAndMailChannelTest.java` | 如人工入口新增准备调用，按实际需要同步已有直接构造服务的 mock/夹具；不能用单测替代真实 MySQL 互斥证据。 |

预计 **2个生产文件 + 1个既有IT，必要时同步1个既有单测**。NotificationMapper.xml/Java、RevocationCascadeMapper 和正式 HTTP 接口原则上复用；没有证据要求必改，实际实施如需偏离应单列原因。

锁序风险主要在：协调锁取晚、准备事务过早提交，以及持通知锁后再反向补账号/父行锁。必要审计可能触及账号外键，因此不能省略现有账号准备后再假定没有等待问题。完整写事务加入固定角色协调锁会延长其串行范围；人工用例仅含数据库操作，不应加入邮件或其它网络调用。本评估不作容量或任意交错无死锁证明。

### 5. 回归与验收面

| 场景 | 必须验证的行为 |
|---|---|
| 撤权先取得协调锁并提交 | 人工请求随后判权为404；通知保持管理员承接的 PENDING/version，未新增越权完成人工审计。 |
| 人工先取得协调锁 | 正式撤权等待人工事务提交；人工在仍有对应事项权限时合法完成；撤权随后成功，不能把已完成事实重新变成待跟进或覆盖完成字段。 |
| 原两个邮件反例 | 发送前失权404、零邮件调用/渠道增量；发送中失权仍提交已发生渠道事实，保留交接和新版本，再404。 |
| 共用权限及合法路径 | 双授权、仅现场、仅报名、仅当前审单指派；owner/creator 旁路、授权期限、组织/场次隔离；列表、详情、重试、人工跟进及本组织管理员/商户收件能力保持。 |
| 新事实与事务 | 读取/确认、人工完成、责任交接及版本变化不被旧结果覆盖；必要审计失败整笔回滚；邮件网络仍在事务外。 |
| 既有回归 | 受影响IT后执行包4既有安全集和相关IT，按新鲜XML分别计数；保留原六反例及已有失败证据。 |

**原审查探针的暂停位置需要随新互斥协议调整。** 它在人工对象查询前暂停，此时补修后的人工事务可能已持协调锁；继续同步要求撤权先返回，会让撤权等待人工、人工测试又等待撤权。应在协调锁取得前安排撤权先行，另构造人工持锁先行并观察真实 MySQL 等待后放行。保留原 target 探针与失败日志，不通过改成无条件200或取消状态断言“转绿”。

T171 留存基线是安全149/149、回归IT108通过及1项可选AI跳过；它们不是本轮新跑结果，也不能替代补修后的人工并发验收。无需重复建设环境或数据库。

### 6. 建议档位：high

本任务是范围收敛的事务授权补修，**建议 high**。根因和反例已经明确，已有锁协议、来源解析及真实测试基础可复用，预计集中在通知域，没有跨域机制重建需求。

需要 high 的原因是：必须同时确认锁取得时机、Spring事务传播、锁持有到提交，以及两个不同合法提交顺序的验收。代码可能很少，但“复用一个会提前提交的准备方法”或“只修SQL当前读”都可能让表面用例通过而保留窗口。medium 的主要风险在这些边界与探针调度；现有不确定性及改动面不足以要求 xhigh/max。该判断针对本次具体补修，不沿用旧任务档位。

机制修复边界不变：历史数据只登记，不修异常行、不补跑级联；自动停招/撤公开不动，不新增表、迁移、依赖、Controller、管理API或前端功能。实施及复测通过前包4不关闭。

## 二、agent 自己加的

没有新增功能、补修代码或扩大任务范围。为核实当前证据适用性，额外完成7个关键源码与T171审查输入的哈希对照，并追踪现有 prepareRetry 的事务传播与原探针暂停顺序；上述“准备事务不可提前释放锁”和双顺序探针安排均属于本次修法完整性评估。

本轮仅新增本指定报告，没有修改源码、正式测试、配置、旧报告或 remediation-log.md；没有运行测试、连接数据库、建立备份/分支/工程/数据库/环境或执行Git写操作。一次辅助检索误将PowerShell参数传给rg，随后改用定向读取完成核对，不涉及文件或业务写入。

未重新验证运行环境、数据库当前状态、外部邮件服务商或生产容量；动态结论基于明确标注的T171留存实测证据。
