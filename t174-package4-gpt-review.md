# T174：包 4 失权级联 GPT 独立审查

日期：2026-12-12（Asia/Shanghai）。审查者：本会话 GPT agent。实际执行模型及生效推理档位：未提供。

## 一、提示词要求的

### 1. 审查结论

**不通过。发现并实际复现 2 项 P2 / OWNED_DEFECT，建议分别以 `high` 定向补修。包 4 尚不满足整包审查通过条件。**

| 编号 | 级别 | 缺陷 | 建议补修档位 |
|---|---|---|---|
| T174-R-01 | P2 / OWNED_DEFECT | 组织认证在更新审核期间到期，随后批准存在有效期间断的新认证，旧市集及 ACTIVE 参与公开直接重新可见，无新的人工公开记录。 | high |
| T174-R-02 | P2 / OWNED_DEFECT | 邮件重试暂停期间，人工先完成跟进、再撤权；迟到的邮件结果仍把已完成通知的 owner 改派管理员并增加版本。 | high |

本会话重新核对最终代码并执行测试。既有验收集全部必测通过，但新增反例存在明确业务断言失败，因此不能用既有回归结果替代整包结论。本次没有代作补修。

### 2. 阅读范围、审查输入与只读边界

已通读根目录下 T163、T165、T168、T171 的执行与审查报告，以及 [T173 执行报告](t173-manual-followup-fix.md)、[T173 审查报告](t173-manual-followup-review.md)，并阅读 [remediation-log.md](remediation-log.md#L4512) 中从 T163 到 T173 的包 4 留档。历史结论仅用于识别曾经修过的路径；下文结论来自本会话的代码、真实执行和数据库证据。

核对的正式规则包括 [docs/01](docs/01-产品需求与业务规则.md#L98) 的 DEC-2C-04/05、正常更新与恢复边界、事项权限交集及逐对象人工公开要求，以及 [docs/04](docs/04-安全隔离与验收基线.md#L16) 的即时权限收缩、全访问路径隔离和通知重试重判要求。没有修改这些规则。

本轮 [输入清单](backend/target/t174-input.json) 于 **08:37:59 +08:00** 保存，HEAD 为 `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`。结束比对确认：

- **385/385 个 backend/src 文件未变，新增、删除均为 0**。
- 输入覆盖的后端、前端、正式文档、既有根报告及 pom 等 **473 个文件全部未变**，包括 remediation-log.md。
- 保留接手时已有的 dirty/untracked 内容；没有 Git 写操作，也没有把累计 git diff 归为本轮改动。
- 正式代码、正式测试、配置、依赖、迁移和开发库业务数据均未修改。新增产物仅为本报告及既有 backend/target 内的审查探针、脚本和运行证据。

所有写入测试使用既有 Maven 工程、`it` profile、随机端口真实 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1 和既有测试 bucket。启动前由 IsolatedTestDatabaseGuard 校验目标，清表前再次检查精确库名。没有创建数据库、测试工程、venv、沙箱或新环境，没有部署服务或重启容器。开发库只通过 MySQL CLI 的显式 READ ONLY 一致性事务读取，没有由 Spring/Flyway 接入。凭据只由既有环境入口载入进程，报告及汇总不采集 XML 的环境属性或密钥。

### 3. 五类失权入口的最终实现

| 入口 | 本次核实的实现 | 结论 |
|---|---|---|
| 账号角色撤销 / 账号停用 | AccountGovernanceServiceImpl 的受控方法先取得固定 PLATFORM_ADMIN 角色行协调锁，再锁父范围和账号；结束当前成员及其授权、指派，交接未完成责任并撤销全部活跃 Refresh。停用最后用 NOWAIT 升级账号锁，冲突整笔回滚。未新增生产管理 HTTP API；实测使用 test profile 内桥接。 | 主链及原子性通过。 |
| 组织成员撤销 | OrganizerMemberServiceImpl 在同一协调边界内撤成员；RevocationCascadeService 结束该成员当前授权及指派，生成管理员显式改派待办，将旧 PENDING 待办标为 TRANSFERRED 并创建承接待办，转交 PENDING 通知 owner，撤销该账号全部活跃 family。 | 主链、真实通知交接、重授不复活及会话交错通过。 |
| 单场事项授权撤销 | 按组织、场次及事项交接责任；工作人员的 APPLICATION_REVIEW_ASSIST 撤销还结束同场审单指派。其它市集、其它事项及会话保留。幂等重放先校验当前调用人，再识别成功重放，之后才检查新请求目标可用性。 | 稳态权限、交接、重放通过；已完成通知的迟到邮件写回存在 R-02。 |
| 主办组织认证失效 | OrganizerCertificationServiceImpl 记录本域当前事实、必要审计和历史，不遍历改写市集。公开端点读取时检查当前效力、有效期及公开后的失效历史；认证失效仍保留登录。 | 显式失效主链通过；自然到期后更新的公开恢复存在 R-01。 |
| 商户主体 / 经营资质认证失效 | 认证域保留原事实与历史，主体失效单向暂停资质适用，恢复须人工重检。ACTIVE 公开检查当前双认证、时间窗、资质门禁、申请重审与失效游标；POST_EVENT 按既有历史规则处理。登录保留。 | 已执行的双入口、期限、恢复及历史边界通过。 |

主要调用链为 [RevocationCascadeService](backend/src/main/java/com/zcx/service/identity/RevocationCascadeService.java)、[AccountGovernanceServiceImpl](backend/src/main/java/com/zcx/service/identity/impl/AccountGovernanceServiceImpl.java#L61)、[OrganizerMemberServiceImpl](backend/src/main/java/com/zcx/service/organization/impl/OrganizerMemberServiceImpl.java#L151)、[MarketAuthorizationServiceImpl](backend/src/main/java/com/zcx/service/market/impl/MarketAuthorizationServiceImpl.java#L169) 及相应 Mapper。

角色/成员撤销、停用以成功事务提交为旧令牌失效边界。直接数据库运维 SQL 不会触发 Java 级联；本报告的入口结论限受控服务和正式 API。组织/商户认证入口没有新增逐场风险提示或历史补扫，这些扩展不计作已实现功能。

### 4. 必须补修的缺陷

#### T174-R-01：组织认证到期后批准更新，旧公开静默恢复

**级别：P2 / OWNED_DEFECT。建议补修档位：high。**

**代码证据。** [FoodMarketMapper.xml:64](backend/src/main/resources/mapper/market/FoodMarketMapper.xml#L64) 的 publicOrganizationBoundary 检查当前认证起止时间，但用于阻止旧公开恢复的历史条件只识别 `to_effect_status IN ('INVALIDATED','REJECTED')`。[OrganizerCertificationServiceImpl:284](backend/src/main/java/com/zcx/service/organization/impl/OrganizerCertificationServiceImpl.java#L284) 批准更新时替换当前有效期，随后 [第 327 行](backend/src/main/java/com/zcx/service/organization/impl/OrganizerCertificationServiceImpl.java#L327) 按存储状态追加历史。更新在审期间自然到期，存储状态仍为 APPROVED_VALID，提交和批准留下的都是 APPROVED_VALID→APPROVED_VALID；没有被公开过滤识别的到期中断依据。

[MarketCloseoutMapper.xml:128](backend/src/main/resources/mapper/closeout/MarketCloseoutMapper.xml#L128) 的组织失效游标同样仅识别 INVALIDATED/REJECTED。[publicList](backend/src/main/java/com/zcx/service/closeout/impl/MarketCloseoutServiceImpl.java#L235) 先检查市集公开边界，因此当前日期门禁在更新后重新成立时，旧 ACTIVE 参与公开也随之通过。

**实际复现路径。** [独立探针](backend/target/T174ReviewMySqlIT.java) 的 `independentExpiredOrganizationRenewalMustNotRepublish`：

1. 使用既有测试夹具及正式 HTTP 完成市集、ACTIVE 参与公开，游客可见 1 条参与记录。
2. 在组织认证仍有效时，通过正式 `/certification/updates` 提交正常更新，返回 202。
3. 仅调整测试库认证日期，模拟更新审核期间原认证自然到期；不伪造审核、公开或通知结果。游客市集详情实际返回 404。
4. 通过正式 `/certification/decision` 由平台管理员批准更新，返回 200。新有效期起点明确晚于旧有效期终点，存在真实时间间断。
5. 不执行市集发布或参与公开决定。游客市集详情却恢复 **200**，旧 ACTIVE 参与公开恢复 **1 条**。市集三轴/版本及参与公开状态/确认/版本均与前态相同，市集新增公开历史为 **0**。

最终证据：[t174-probes-2.log:76](backend/target/t174-probes-2.log#L76)，请求 `req_e62e944d743dc891887845ef651fa0be`。旧有效期结束为 `2026-12-12T00:50:35.067301 UTC`，新有效期开始为 `2026-12-12T00:50:36.134251 UTC`。认证历史仅有 SUBMITTED、APPROVED 两条 APPROVED_VALID→APPROVED_VALID。断言“仍应 404”实际得到 200，测试失败，未发生前置或环境错误。

另设连续有效的正常更新对照：同样通过正式更新和批准，公开继续 200、参与公开仍 1 条、市集事实不变，见 [同日志第 74 行](backend/target/t174-probes-2.log#L74)。因此补修不能把所有正常更新都强制隐藏。

**影响。** 认证效力曾中断后的旧公开重新对游客可见，跳过新的人工公开判断。这里复现的是读投影重新放行；没有观察到自动将数据库公开状态写成 PUBLISHED。证据限主办组织自然到期场景，不将其扩大为已复现商户认证的同类问题。

**最小补修方向。** 在认证更新批准与公开判据之间保留并识别原有效期已经中断的事实，纳入市集和参与公开的恢复门禁，须由新的人工公开依据覆盖后才放行；可利用既有认证历史/审计及有效区间实现。保留连续有效更新的合法展示，不新增自动 STOPPED/WITHDRAWN、批处理、历史修复或商户确认门禁。验收应同时覆盖“更新在审时到期”“连续有效更新”及既有显式失效恢复。

#### T174-R-02：人工先完成并撤权后，迟到邮件仍改派已完成责任

**级别：P2 / OWNED_DEFECT。建议补修档位：high。**

**代码证据。** [NotificationDeliveryService.lockCurrent:141](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L141) 无条件计算 currentOwner；即使锁定后通知为 RESOLVED，也会执行 updateDeliveryOwner、增加版本并记录 owner 重判审计。[finishRetry:112](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java#L112) 在保存渠道结果之前调用该方法，后续“仅 PENDING 且版本/owner 未变才自动完成”的判断无法保护先前已被改写的 owner。

撤权的 [followupsForUpdate](backend/src/main/resources/mapper/identity/RevocationCascadeMapper.xml#L65) 明确只选 PENDING。因此人工先完成再撤权时，撤权本身正确保留完成记录，迟到的邮件结果却额外改派已经结束的责任。

**实际复现路径。** `independentSlowRetryAfterManualCompletionAndRevocationPreservesOwner`：

1. 正式参加决定产生 PENDING 通知，原 owner 为工作人员。发起正式邮件重试，在 SMTP 入口暂停，实测该点无活动数据库事务。
2. 同一工作人员通过正式人工跟进接口完成 MANUAL_CONTACT，返回 **200**；通知为 RESOLVED、owner=3、version=1。
3. 管理员通过正式接口撤销该人员本场 APPLICATION_REVIEW_ASSIST，返回 **200**。独立查询确认已完成通知完整快照仍保持原样。
4. 放行邮件受理结果，继续执行真实结果事务。旧调用人重试响应 **404**，EMAIL 尝试 **+1** 已提交，但已完成通知变成 **owner=1（管理员）、version=2**。

最终证据：[t174-probes-2.log:73](backend/target/t174-probes-2.log#L73)，请求 `req_fb372a8aebe1f344681fc58b3cd4ed4c`。账号编号均为测试库虚构数据。

| 字段 | 人工完成、撤权提交后，邮件尚未返回 | 邮件结果提交后 |
|---|---|---|
| owner_account_id | 3，原工作人员 | **1，管理员** |
| version | 1 | **2** |
| followup_status_code | RESOLVED | RESOLVED |
| followup_channel_code | MANUAL_CONTACT | MANUAL_CONTACT |
| followup_by_account_id | 3 | 3 |
| 人工备注及完成时间 | 已提交的原事实 | 保留 |
| EMAIL 尝试增量 | 尚未写回 | +1 |

**影响及边界。** 已经合法完成、且撤权本身未交接的记录，被迟到的渠道处理重新记到管理员名下，产生不应发生的责任与版本变动。完成状态、操作人和备注没有被覆盖；旧调用人结果读取也已正确拒绝。该发现不等同于新越权发送、旧人员重新成为 owner、死锁或跨租户访问。

**最小补修方向。** 将“未完成责任的当前 owner 重判”与“已发生邮件渠道事实的记录”区分，在通知当前状态锁定后限定可转派状态。RESOLVED 保留原 owner、版本及人工完成事实；渠道尝试仍须提交，失权调用人的结果读取仍应 404。核对复用 lockCurrent 的首次发送完成及重试路径，补齐“邮件暂停→人工完成→撤权→邮件结果”的组合用例，保留 PENDING/NONE 的迟到责任重判与原有协调锁顺序。

SMTP 成功受理为探针注入，用于确定性验证结果事务；人工完成、撤权、数据库更新和 HTTP 返回均为真实实现。未将注入的 SENT 当作外部邮件服务商投递证明。

### 5. 关键机制逐项核验

| 机制 | 本次代码核对及实际验证 | 结论 |
|---|---|---|
| 失权后的旧 Access / Refresh | AuthenticationServiceImpl 登录/刷新/登出先锁账号再操作 token；角色撤销、停用、成员撤销同事务撤销活跃 family，JwtAuthenticationFilter 每次回源校验账号和 family。原双向交错及旧令牌拒绝重新通过。单场撤权保留会话；认证失效保留补认证登录。 | PASS，限成功提交后的旧会话。 |
| 待办与通知交接 | 指派结束、待办 TRANSFERRED/承接创建、PENDING 通知转 owner 分别经过所属域的 MANDATORY 服务。原报名决定和提醒真实通知交接通过；原收件人及商户空收件范围保留，其它组织/场次/事项不受影响。 | PASS，未完成责任范围。 |
| 迟到通知不回挂失权人员 | 创建与结果写回共用撤权协调锁、父行和账号锁；SMTP 在短事务之间。原迟到报名用例通过；新增正式摊位调整提交后暂停通知创建，再正式撤现场授权，放行后通知承接给本组织管理员，报名授权保留，商户仍为收件人。 | PASS；新增证据见 probes-2.log 第 75 行。 |
| 通知跟进的事项权限 | 四个跟进查询共用真实来源 JOIN 和 scope 筛选；报名指派仅放行报名。双授权、仅现场、仅报名、仅当前审单指派、owner/creator 旁路、未来/过期及跨组织/场次矩阵重新通过，列表在分页前过滤。 | PASS，已执行矩阵范围。 |
| 人工跟进与撤权互斥 | recordFollowup 首先经代理调用 MANDATORY prepareFollowup，协调锁先于角色和对象读取，覆盖更新、必要审计和结果读取至外层提交。撤权先提交则人工 404 且 PENDING/version/审计不变；人工先行则撤权真实等待，人工 200 提交后撤权 200。 | PASS；regression-2.log 第 293、307 行。 |
| 必要审计及传播 | 无外层事务调用准备方法被真实 Spring 代理拒绝；必要审计故障下人工实际 503、通知快照及审计回滚，解除故障后可合法完成。原撤权审计故障和提交后通知失败隔离也重新通过。 | PASS；regression-2.log 第 309 行及原撤权专项。 |
| 邮件期间新事实保留 | 已读、确认、人工完成及 PENDING 交接的原独立场景通过；组合时序仍会改写已完成 owner/版本。 | **FAIL，R-02**。 |
| 公开侧过滤 | 当前失效/未来生效/到期、商户双认证与资质门禁过滤通过；显式失效后恢复仍隐藏。FACT_ENDED/TERMINATED/CANCELED 最小市集历史与 POST_EVENT 边界通过，未公开/撤回不恢复。自然到期后更新存在漏口。 | **FAIL，R-01**。 |

锁序为固定角色协调行→市集父行→组织父行→账号→关系/通知；人工准备加入外层事务，邮件 prepare/finish 为独立短事务，SMTP 无持锁事务。新增/接受成员、授权和审单指派也进入同一协调边界。停用保留先 S 后 NOWAIT 升级方案及冲突回滚。

本轮原撤权套件重新验证 **22 次真实 MySQL 等待**：user_account 12、business_role 4、organizer 2、merchant 2、food_market 1、todo_item 1。通知双向交错另 **2 次**，人工先行另 **1 次**，共 **25 个场景**。原日志额外有 1 条通知撤权先行的通用辅助标记，未重复计数。等待由 performance_schema.data_lock_waits 确认；新增邮件/迟到创建的 latch 调度不额外计作数据库等待。有限构造不证明任意全系统交错或生产吞吐。

### 6. 本会话实际测试、反例与失败记录

回归窗口：**08:38:40.1842831 → 08:46:36.9855679 +08:00，BUILD SUCCESS**。

| 测试集 | 本次结果 |
|---|---|
| 安全 / 单元 / 契约，47 套 | **149/149**，0 失败、0 错误、0 跳过 |
| RevocationCascadeMySqlIT#cascade* | **17/17** |
| RevocationNotificationMySqlIT#review* | **11/11**，原六反例是子集 |
| OnsiteNotificationAndRetryMySqlIT#audit* | **19/19**，含两个邮件权限反例、人工两个顺序和权限矩阵 |
| Slice0 FullStack | **4/4** |
| Slice2 Runtime | **20 通过、1 可选外部 AI 跳过** |
| Slice3 / Slice4 / Slice5 Runtime | **14/14、16/16、11/11** |
| 回归 IT 合计 | **113 项：112 通过、0 失败、0 错误、1 跳过**；47 项包 4 专项与 65 项其它必测分开统计 |
| T174 独立探针最终批次 | **4 项：2 通过、2 失败、0 错误、0 跳过**；两项失败对应 R-01、R-02 |

最终探针窗口：**08:49:33.6917030 → 08:50:37.7327487 +08:00，BUILD FAILURE**。

四项独立探针为：正常更新审核期间自然到期后的公开恢复（失败）、持续有效更新的公开保留（通过）、人工完成再撤权后的迟到邮件写回（失败）、正式现场调整的迟到通知责任重判（通过）。这些场景由本会话构造；复用既有夹具与 HTTP 工具，不照搬此前“通过”结论。

原始证据：[回归日志](backend/target/t174-regression-2.log)、[最终探针日志](backend/target/t174-probes-2.log)、[结构化汇总](backend/target/t174-evidence.json)。汇总核对 **56 份本轮新鲜 XML：47 安全、8 回归 IT、1 独立探针**，保存逐项状态、失败/跳过消息及文件哈希，未采集 XML 环境属性。独立探针与原六反例不重复加入回归通过数。

实际入口：

```powershell
& ./backend/target/t174-run.ps1 -Stage regression -Suffix '-2'
# target 内探针使用既有测试类路径，以 javac -proc:none -encoding UTF-8 编译到 target/test-classes。
& ./backend/target/t174-run.ps1 -Stage probes
& ./backend/target/t174-run.ps1 -Stage probes -Suffix '-2'
```

脚本载入既有 t160-test-env.ps1，显式核对精确测试库 URL，T109_REAL_AI=false，以 Maven offline 执行。完整 Maven 参数与时间见 [回归元数据](backend/target/t174-regression-2-run.json)、[最终探针元数据](backend/target/t174-probes-2-run.json)。跳过项为 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，不计通过。

保留的本轮中间结果：

- 首次回归因工作区外既有 .m2 缓存锁文件写权限受阻，未进入测试，见 [t174-regression.log](backend/target/t174-regression.log)。随后通过执行端权限机制运行同一既有工程，无自动审批拒绝遗留。
- 首轮四探针同样为 **2 通过、2 失败、0 错误**，见 [t174-probes.log](backend/target/t174-probes.log) 和 [首轮逐项结果](backend/target/t174-probes-first-results.json)。随后仅收紧 target 探针：改成认证仍有效时提交更新、在审核期间到期，新有效期明确存在间断；原断言保持。最终仍复现两项缺陷，未改生产实现或正式测试使其通过。
- 两次 target 探针编译均成功。辅助读取曾使用错误 DTO 路径、对旧输入文件列表误按字典访问；按实际路径和结构纠正后完成，不计作测试失败或通过。

### 7. 开发库、5 行异常、20 个市集及自动处理边界

开发库证据窗口：**08:38:03.7809718 → 08:51:01.3175135 +08:00**。前态在测试前采集，未事后重建。

[前态](backend/target/t174-dev-before.json)、[后态](backend/target/t174-dev-after.json) 使用已检查的同一摘要算法：在 READ ONLY 一致性事务中对每张表全部列生成逐行 SHA-256，排序后汇总。实测 `transaction_read_only=1`，MySQL 8.4.11。

- **53 张业务表、653 列的逐表行数及全字段摘要 53/53 相同**，总 SHA-256 前后均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`。
- 另外逐表对比 T163、T165、T168、T171、T173 执行前快照及 T173 审查后快照，共 **6 份历史快照**；行数、全部列摘要及异常列表均与本轮后态一致。此结论来自实际 JSON 内容比较，未只采信报告中的相同摘要文字。
- [本轮数值元数据](backend/target/t174-dev-metadata.json) 确认含 Flyway 为 **V29、54 表、663 列**，无 session_version；无有效角色且仍有未撤销未过期 Refresh 的账号为 **0**。旧摘要算法字符串 MAX(version)=9 的字段保留，实际迁移版本按数值 MAX 核为 29。

5 行历史异常的引用及全部字段摘要保持不变，仍为 WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

失效主办方下相关市集仍为 **20 个**，逐条引用已在元数据登记：

| 生命周期 | 报名状态 | 公开状态 | 数量 |
|---|---|---|---|
| CREATED_NOT_OPEN | OPEN | UNPUBLISHED | 10 |
| STARTED | STOPPED | UNPUBLISHED | 10 |

**只登记，未修改异常行或这 20 个市集，也未补跑历史级联。** 全字段表摘要同时覆盖这些记录，未把仅计数相同当作全部字段未变的证据。

核查撤权、账号治理、组织认证及商户认证调用链，没有发现包 4 新增自动停招、自动撤公开、自动撤参加决定、释放摊位或停业。STOPPED/WITHDRAWN 的写入保留在已有显式市集命令/公开动作中；认证失效入口没有增加这些写链，配置与迁移未变。原真实 IT 和本轮探针均检查相关市集/公开事实不被失效读过滤改写。**此项边界通过；R-01 是认证恢复后读过滤漏放，不是自动改写公开状态。**

摘要证明各取证时点的可观察数据一致，不能排除外部在窗口中修改后完全还原的瞬时行为。没有前端/live、外部真实 AI、外部邮件服务商或生产容量验收结论。

## 二、agent 自己加的

没有新增产品功能、业务补修、正式测试或规则。本会话自行选择以下补充验证方式，全部位于既有 backend/target：

1. [T174ReviewMySqlIT.java](backend/target/T174ReviewMySqlIT.java) 四项独立探针：更新在审期间到期、持续有效更新对照、人工完成→撤权→邮件结果的组合时序，以及正式现场调整的迟到通知。测试库 SQL 仅准备时间/身份等前置，通知、更新审核、人工跟进及撤权的被测结果均由真实服务/HTTP 生成。邮件受理注入及 spy/latch 只控制所需时序，没有替换权限或数据库结果。
2. [输入采集脚本](backend/target/t174-input.py)、[运行脚本](backend/target/t174-run.ps1)、[只读元数据脚本](backend/target/t174-readonly-metadata.ps1) 和 [证据汇总脚本](backend/target/t174-collect.py)，用于固定输入归属、限定既有测试库、检查 XML 新鲜度、保存失败及对比源文件/数据库摘要。开发库全表摘要复用已审读的既有 t160-readonly-db.ps1。
3. 对到期反例增加“提交时仍有效、批准后存在实际间断”的精确前置，并保存首轮失败结果。对历史零变动增加六份历史快照的逐表内容比较。

这些是审查取证产物，没有另建测试工程或环境。既有报告和 remediation-log.md 保持原样，本次返回报告固定为本文件。

**最终结论：T174 不通过。先定向补修并复测 T174-R-01、T174-R-02，再重审包 4。** 本次未实施补修；未验证前端/live、外部真实 AI、外部邮件服务商及生产容量。
