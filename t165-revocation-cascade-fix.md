# T165：撤权级联 R-01 至 R-04 补修与审查

日期：2026-12-11（Asia/Shanghai）。状态：**补修完成，GPT 非独立审查通过；包 4 在 T165 指定验收范围内关闭**。Gemini 独立审查仍待额度恢复，本结论不等于独立审查通过。

结果：R-01 至 R-04 均已补修，原六反例 **6/6** 转绿；最终安全 **149/149**、原撤权专项 **17/17**、补修专项 **11/11**、其它必测 IT **65/65**。另 1 项外部真实 AI 未启用，不计通过。原有 22 次及新增 2 次真实 MySQL 等待交错通过；邮件暂停期间撤权完成、PENDING 前责任重判通过。开发库 **53/53** 表摘要、5 行历史异常不变。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。派发要求执行 max、审查 max，不将派发值当作运行端证明。

## 一、提示词要求的

### 1. 输入、范围与规则

依据 T163 审查报告、执行报告、T163 留档和 T164 评估完成定向补修。起始源码/资源/测试哈希、HEAD、正式规则及原报告哈希、日志旧前缀记录在 [t165-input.json](backend/target/t165-input.json)。保留既有 dirty/untracked 内容，没有重建基线、分支、备份、沙箱、数据库、隔离环境或测试工程。没有部署候选服务、重启现有容器、新增依赖、迁移或生产 API。

R-01/R-02 共用通知责任解析和撤权互斥协议；R-03/R-04 为定向边界修复。没有自动停止报名、撤回公开、撤销参加决定、释放摊位或停止经营，DEC-2C-04/05 和正式规则未改。开发库只读取证，不补扫或修改历史数据。

### 2. 四项补修

| 缺陷 | 最终改法 | 验证要点 |
|---|---|---|
| R-01 / P1 | 通知治理范围从稳定 source_event_key 的申请引用解析，覆盖 ACTIVITY_ADMISSION 和 TODO:ADMISSION 提醒；撤权通知选取和账号父锁范围共用解析片段。查询返回治理组织/场次，承接和必要审计据此执行；写入仍只转 owner。 | 三种正式通知经真实 HTTP 生成，撤权后 owner 为本组织管理员，PENDING 和原收件人保留；商户收件箱仍可见，管理员可接管，其它组织拒绝；其它场次和组织通知未变。 |
| R-02 / P1 | 通知创建与投递结果写回分别在 REQUIRES_NEW 短事务中执行，均先取现有固定角色互斥锁，再锁市集/组织父行、账号，最后写通知。SMTP 在这两个事务之间、事务外执行。创建及转 PENDING 前均重新判断当前 owner；失去对应权限才转合法承接者。 | 创建先行/撤权先行两个真实 MySQL 等待交错；正式决定提交后才创建通知；邮件入口被暂停时撤单场授权仍完成，随后邮件失败转 PENDING 时 owner 重判。仍有效的商户、平台管理员和平台认证审核员责任保留。 |
| R-03 / P2 | 已公开市集的历史分支增加 CANCELED，沿用 venueSummary=null 的最小投影；没有改变公开配置或参与公开 SQL 的取消门禁。 | 合法发布→取消后详情和列表保留历史，商户/摊位仍为 0；未公开和已撤回市集取消后仍 404。 |
| R-04 / P2 | 保留调用人、租户和场次校验，将目标账号可用性/成员锁校验放在有效成功幂等重放识别之后，新请求仍执行全部状态校验。没有改变 IdempotencyGuard、期限或指纹规则。 | 撤授权→目标停用→同键原请求仍 200 且审计不重复；异体同键 409、新键对停用目标 404；调用人被正式撤角色后旧请求仍 401，无成功结果泄漏。 |

关键代码：

- [NotificationMapper.xml](backend/src/main/resources/mapper/notice/NotificationMapper.xml)：稳定来源解析、治理范围、当前 owner 的账号/唯一有效角色/成员/事项授权检查。
- [RevocationCascadeMapper.xml](backend/src/main/resources/mapper/identity/RevocationCascadeMapper.xml)：账号父锁组织集合及 PENDING 通知选取使用解析后的范围；只锁通知行，不把业务来源联表变成反向写锁。
- [NotificationDeliveryService.java](backend/src/main/java/com/zcx/service/notice/impl/NotificationDeliveryService.java)：所属通知域的两个独立写事务及 owner 重判，责任变动与必要审计同事务。
- [NoticeServiceImpl.java](backend/src/main/java/com/zcx/service/notice/impl/NoticeServiceImpl.java)：创建入口 NOT_SUPPORTED，SMTP 事务外调用；既有邮件重试复用所属域渠道记录方法。
- [FoodMarketMapper.xml](backend/src/main/resources/mapper/market/FoodMarketMapper.xml)、[MarketAuthorizationServiceImpl.java](backend/src/main/java/com/zcx/service/market/impl/MarketAuthorizationServiceImpl.java)：取消历史分支与重放顺序。

### 3. 通知责任、可见性与锁顺序

通知原有 organizer_id/market_id 继续表示收件可见范围；空范围的商户决定通知没有被统一填组织、市集。治理范围通过业务来源只读推导，不能将空范围一律当成平台事项；已知活动来源不能解析时拒绝本次通知写入并走原提交后失败留痕，不把责任交错投到平台管理员。

同一解析机制覆盖既有现场来源的现场/整改引用，使共享通知入口不误分配现场责任。合法商户只在本人业务/收件关系成立时保留；平台认证审核员限平台范围，平台管理员保留其合法治理范围；组织工作人员必须仍具本组织有效成员及相应场次事项授权，单看 ACTIVE 或成员有效不够。承接者也重新核验当前权限。

通知创建和邮件结果写回都先进入既有 PLATFORM_ADMIN 固定角色行互斥，再取市集 S、组织 S、账号 S，最后通知行锁。与撤权共享同一协调顺序，没有“已锁通知→反取撤权协调锁”的新增链路。现场/准入业务事实只读解析，不反写其它业务域。

创建事务先提交站内通知和站内渠道事实；随后 SMTP 调用不占用业务事务或权限互斥锁；结果事务重读当前通知、重新核验责任，原子记录渠道结果与必要 PENDING。两个写事务失败均由既有提交后调度捕获、独立留痕，不回滚已提交的参加决定等主事实。原收件人、创建人、读取/确认、触达及跟进结论不因责任重判被覆盖。

本轮没有引入队列、历史补扫、延时重试或新会话机制。固定角色锁仍会串行化权限与通知写入的短事务；未作生产吞吐或任意全系统交错证明。

### 4. 实际验证

原审查六个反例原有预期保持，已固化到既有测试工程内 [RevocationNotificationMySqlIT.java](backend/src/test/java/com/zcx/api/RevocationNotificationMySqlIT.java)，增加五项补修边界用例，共 11 项。没有改写原 target 探针或原失败日志。

| 验证集 | 结果 |
|---|---|
| 原审查六反例，第一次业务复跑 | **6/6**，`t165-six-probes-2.log`，18:33:45 BUILD SUCCESS。 |
| 通知单测定向集 | **7/7**，`t165-focused.log`。 |
| 补修 IT 定向集 | **11/11**，`t165-focused.log`，18:37:20 BUILD SUCCESS。 |
| 最终安全/单元/契约，47 套 | **149/149**，0 失败、0 错误、0 跳过。 |
| 最终原撤权专项 | **17/17**，0 失败、0 错误、0 跳过。 |
| 最终补修专项 | **11/11**，其中原六反例 **6/6**；0 失败、0 错误、0 跳过。 |
| 最终其它相关 IT | Slice0 **4/4**、Slice2 **20 通过/1 可选跳过**、Slice3 **14/14**、Slice4 **16/16**、Slice5 **11/11**，无失败/错误。必测共 **65/65**。 |

最终于 **18:44:44 BUILD SUCCESS**；IT 共 **94 项：93 通过、0 失败、0 错误、1 跳过**。跳过项为 Slice2 的 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，T109_REAL_AI 未启用，未将其算通过。

[t165-evidence-summary.json](backend/target/t165-evidence-summary.json) 逐项保存当前 XML 结果、原六反例状态和输出、源码归属及哈希、保护文件比对、前序运行日志哈希。原撤权套件 22 次等待与补修套件新增 2 次等待分开统计，共 24 次；新增“撤权先行”同时调用既有等待辅助方法并打印业务标签，仅计一次，未重复累加。邮件暂停是事务边界证据，不额外计作 MySQL 等待。

最终命令（既有环境入口仅载入进程环境，不输出凭据）：

```powershell
. ./backend/target/t160-test-env.ps1
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,RevocationNotificationMySqlIT#review*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify
```

原始日志 [t165-final-validation.log](backend/target/t165-final-validation.log)，结构化汇总由 [t165_collect_evidence.py](backend/target/t165_collect_evidence.py) 生成，仅统计本轮新鲜 XML，按 47 个安全套件和 7 个 IT 分开核对。六个原审查反例是 11 项中的子集，不额外累加。

测试使用既有 it profile、随机端口真实 Java HTTP、food_market_platform_test、Redis DB 1、food-market-platform-test bucket。启动和清表前均有数据库防呆校验，新增夹具逐次断言精确测试库名。主业务和撤权动作走正式 HTTP；受控账号钩子沿用测试 profile 内桥，不新增生产管理 API。

两种新增互斥交错先由 latch 暂停真实事务，再用 performance_schema.data_lock_waits 确认业务角色行真实等待后放行；不会把 latch 本身计作 MySQL 等待。邮件暂停用例执行真实业务和撤权 HTTP，只暂停邮件入口并断言事务外，随后仍调用原发送方法；不冒充外部真实 SMTP 服务商验证。

其它组织/场次、商户收件箱与合法 owner 均经真实 SQL/HTTP 检查。调用人撤角色用例仅用测试 SQL 准备第二位管理员，避免因缺少承接者而拒绝撤权；撤角色和旧请求重放仍走真实受控服务/HTTP，不用 SQL 伪造撤权结果。

### 5. 首轮失败不抹去

[t165-six-probes-1.log](backend/target/t165-six-probes-1.log) 为 **6 项失败、0 错误**：六项都在业务前置 HTTP 返回 401，未进入原缺陷断言。新增 Mapper 片段跨命名空间引用未完全限定，已改为完整 refid；同时修正 MyBatis 对全空平台范围返回 null 的处理，保留合法平台通知。随后同一六项 6/6 通过，没有放宽 HTTP 鉴权或原反例预期。

现有 JWT 过滤器会把下游运行异常归为 401，首轮响应本身没有暴露原异常堆栈；没有借本任务重构过滤器或改变其错误合同。该失败日志与原 T163 六反例失败证据均保留，不将最终通过表述为从未失败。

### 6. 历史数据与改动归属

开发库前态：[t165-dev-before.json](backend/target/t165-dev-before.json)，由既有 MySQL CLI 显式 READ ONLY 一致性事务在改代码/跑 IT 前取得。53 表、653 列全字段逐行摘要为 **C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B**，5 行历史异常仍在，没有由 Spring/Flyway 连接开发库。

前后取证窗口为 **18:27:11.0979597 → 18:45:50.4723659 +08:00**。最终 [t165-dev-after.json](backend/target/t165-dev-after.json) 与前态的 **53/53** 表行数和全字段摘要完全相同，总 SHA-256 仍为上述 C6746787…06A541B；[t165-dev-comparison.json](backend/target/t165-dev-comparison.json) 的 digestEqual、anomaliesEqual 均为 true。

[t165-dev-metadata.json](backend/target/t165-dev-metadata.json) 确认开发库 MySQL 8.4.11、会话只读；含 Flyway **V29、54 表、663 列**，无 session_version。无有效角色且仍有未撤销未过期 Refresh 的账号当前 **0**；失效组织相关市集仍 **20**：10 条 CREATED_NOT_OPEN/OPEN/UNPUBLISHED、10 条 STARTED/STOPPED/UNPUBLISHED。只登记，没有修复或补跑历史级联。原摘要脚本字符串 MAX(version)=9 的记录保留，元数据以数值 MAX 核实 29。

五行 WITHDRAWN/POST_EVENT/MANUAL_CONFIRMATION/merchant_confirmed=1/version=7 的引用及全字段摘要均未变：pub_0046c68d99763d2f5f69a3a6e7c2fc45、pub_138e8e3aeba520e43f508e17b3124ae8、pub_167d97bb3487071fabde172a29b17d54、pub_38bf6d46edd62dd91af7a5b5e13ba0a3、pub_96bc14bf7fff6054bc60ba62b7181102。摘要只证明窗口前后可观察状态相同，不声称排除外部修改后完全还原的瞬时变化。

本轮源码范围为 **7 个既有文件修改、3 个文件新增、0 删除**，共 **10 文件（8 生产、2 测试）**。新增范围只读 record、通知短事务服务和补修 IT；既有改动为通知 Mapper Java/XML、撤权 Mapper XML、市集公开 Mapper XML、授权 Service、通知 Service 和通知单测。完整清单及最终哈希见汇总。原 T163 两份报告、正式 docs/01/02 和 pom 哈希全部未变；生产 Controller、配置、迁移亦不在本轮源码改动中。

哈希清单用于区分本轮与既有 dirty 源码，不是备份或完整文本 diff；不将 backend/src 清单扩大为全部工作区基线。T163 报告和原日志内容保留，T165 只在日志末尾追加。

### 7. GPT 审查意见与验收

性质：**GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。

**审查结论：通过，限 R-01 至 R-04 和 T165 明确验收范围。** 源码复核及最终真实测试没有留下本包阻断项，包 4 按本任务口径关闭；保留 GPT 非独立性质及 Gemini 后续独立审查事项，不扩大为生产容量、任意交错或全系统验收通过。

| 验收项 | 结论 |
|---|---|
| R-01 正式通知交接 | **PASS**，三种原反例通过，解析治理范围但不改商户收件范围。 |
| R-02 迟到通知与邮件锁边界 | **PASS**，原反例、两个新增真实互斥交错及事务外邮件暂停/单场撤权/PENDING 重判通过。 |
| R-03 取消历史 | **PASS**，详情和列表最小摘要保留；未公开/已撤回不恢复，商户摊位不公开。 |
| R-04 成功重放及当前调用人权限 | **PASS**，后续停用不破坏成功重放；异体同键、新键和已撤调用人仍拒绝。 |
| 六反例、共享入口及隔离 | **PASS**，六反例 6/6；其它组织/场次、商户收件、合法商户/平台认证责任保持。 |
| 回归 | **PASS（必测范围）**，149 安全 + 17 原专项 + 11 补修专项 + 65 其它 IT；1 外部 AI 明确未启用。 |
| 历史数据 | **PASS**，53/53 表摘要及五行异常一致，0/20 只登记。 |
| 留档 | `remediation-log.md` 末尾纯追加 T165 的补修结果和本审查意见，旧前缀验证见 [t165-append-verification.json](backend/target/t165-append-verification.json)。 |

未重跑前端/live、全部其它 IT、外部真实 AI、真实邮件服务商或生产负载。已有安全集包含本地 TCP SMTP 验证，不能替代真实提供商验收。通知写入失败不回滚主事实的原专项在最终回归再次通过。没有用业务状态更新、历史修复、重试掩盖问题或放宽原六反例断言取得通过。

## 二、agent 自己加的

没有增加产品功能。为覆盖用户明确要求的共享入口、锁持有时间和隔离验收，额外固化五项真实 IT：通知先行、撤权先行、暂停邮件期间撤单场授权并在 PENDING 前重判、其它组织/场次与合法 owner 保留、调用人撤权后仍拒绝重放；在原六反例中增加收件可见性、取消公开负向及异体同键/新键校验。

新增 NotificationDeliveryService 和治理范围只读投影用于落实上述机制；没有建设通用通知平台、引入异步队列或改变业务状态。target 内新增输入哈希、测试汇总、开发库只读与日志追加验签产物，未新建工程或环境。
