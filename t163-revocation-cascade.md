# T163 第 1 步：地基加固包 4——撤权级联补齐

日期：2026-12-11，Asia/Shanghai。状态：**第 1 步执行完成，执行自检通过；第 2 步审查待执行**。

结果：安全测试 **149/149**、撤权专项 **17/17**、其余必测相关 IT **65/65**；另 1 项外部真实 AI 未启用，不计通过。**22 次真实 MySQL 等待交错**验证会话、授权关系和公开竞态。开发库 **53/53** 表摘要相同，5 行历史异常未动。已修复接手复测发现的停用/待办外键死锁，失败原始日志保留。

实际执行模型、实际生效推理档位：**执行端未提供，无法核验**。派发要求 max，不将派发值冒充运行端证明。

## 一、提示词要求的

### 1. 接手位置与实施边界

沿用前序 T163 的实现、测试和取证，没有推倒重做。接手时已有 `RevocationCascadeService`、受控账号撤权/停用钩子、会话锁调整、公开 SQL 过滤和 14 项专项 IT。前序最近一轮为安全测试 149/149；Slice0 FullStack、Slice3、Slice4、Slice5 共 45/45；Slice2 Runtime 20 通过、1 项外部真实 AI 未启用；专项 13 通过、1 失败，未完成验收。

任务开始证据为 [t163-input.json](backend/target/t163-input.json)：13:44:35、HEAD `d686f392ee5829e1a4e1a5f3629b829fdeff31c5`、377 个原有 `backend/src` 文件哈希及留档旧前缀。接手后的哈希另存 [t163-resume-input.json](backend/target/t163-resume-input.json)。它们不是源码备份，不含完整旧源码，不能生成完整的逐行前后 diff。工作区原有大量跨轮次 dirty/untracked 内容，不能将 `git diff HEAD` 当作本任务增量。

只修改撤权机制及所需测试，没有新增管理 HTTP API、迁移、依赖、前端功能、历史修复脚本或自动批处理。账号控制通过现有 `AccountGovernanceService` 的内部方法提供；测试桥仅在 `src/test` 和 `revocation-test` profile 中存在。没有创建数据库、测试工程、分支、备份、沙箱或新隔离环境，没有部署候选服务或重启现有容器。

### 2. 按 T162 修正选定的机制

| 事项 | 最终实现与规则边界 |
|---|---|
| 旧 Access / Refresh 即时失效 | 复用 MySQL `auth_refresh_token` family 事实。账号角色撤销、账号停用、组织成员撤销在业务事务内撤销该账号全部活跃 Refresh；既有 JWT 过滤器每次检查账号状态和活跃 family，提交后对应旧 Access 立即拒绝。不新增 `sv`、Redis 登录态或 `session_version`；现有 JWT claim 格式不变，不因部署触发集中登出。 |
| 账号角色撤销 / 停用 | `AccountGovernanceService.revokeRole/disableAccount` 为受控服务入口，仅平台管理员；结束成员、事项授权、审单指派，交接责任并撤销会话，同事务落必要审计。空 `roleCode` 明确按 400001 拒绝，不能落入停用逻辑。没有新增生产管理 API。 |
| 成员撤销 | 结束该成员全部当前授权与指派；逐条指派产生管理员显式改派待办；原 PENDING 待办标记 TRANSFERRED 并创建承接待办；跟进通知只更换 `owner_account_id`，保留原收件人、触达和跟进事实。旧会话撤销；再次授予成员关系不会复活旧授权、指派或令牌。 |
| 单场事项授权撤销 | 对工作人员的 `APPLICATION_REVIEW_ASSIST` 联动结束同场指派，交接对应范围责任；保留其它市集、其它授权范围和会话，不全局登出。 |
| 组织 / 商户认证失效 | 保留认证域原有事实、必要审计及资格依赖机制。公开侧读时过滤，禁止把报名轴统一改为 STOPPED、把公开配置统一改为 WITHDRAWN，禁止自动撤销参加决定、释放摊位或停业。登录保留，用于补认证。 |
| 模块所有权 | 按 `docs/02`，指派结束、待办交接、通知跟进转派分别经过其所属 `ReviewerAssignmentService`、`TodoService`、`NoticeService` 的 MANDATORY 内部命令；撤权编排不直接写这些他域表。会话、成员和授权仍在身份授权域内处理。 |

关键实现：[AuthenticationServiceImpl.java](backend/src/main/java/com/zcx/service/identity/impl/AuthenticationServiceImpl.java)、[AccountGovernanceServiceImpl.java](backend/src/main/java/com/zcx/service/identity/impl/AccountGovernanceServiceImpl.java)、[RevocationCascadeService.java](backend/src/main/java/com/zcx/service/identity/RevocationCascadeService.java)。当前服务内账号角色/状态写入须经过受控钩子；数据库运维直接 SQL 不会自动触发 Java 级联，不将其声称为数据库触发器级强制约束。

### 3. 锁顺序与接手后修复的实际死锁

1. 登录先锁账号 X；刷新、登出、回滚后的 family 撤销统一先锁账号再锁 token，避免原来的 token→账号与撤权账号→token 相反。
2. 权限变更、成员新增、邀请接受、授权新增、指派新增共同先锁既有 PLATFORM_ADMIN 固定角色行，串行化授权关系变更。随后按市集 ID 升序取父行共享锁，再按组织 ID 升序取组织共享锁，之后账号共享锁、成员、授权/指派及责任行。父集合发生变化时拒绝当前操作；补核父集合使用 `FOR SHARE NOWAIT`，不持组织锁反向等待新增市集。
3. 组织失效只锁组织认证并写本域事实，不扫描并更新市集；商户认证继续 `merchant → SUBJECT → QUALIFICATION`，不新增认证→市集反向写链。市集公开写入为市集→组织，参与公开为市集→商户→认证；所属域内部命令不改变这些锁序。
4. 接手新增的强制交错复现了停用路径的真实死锁：停用先持账号 X 再等待 todo；在途待办确认先持 todo 再写引用账号的审计。失败保存在 [t163-resumed-probes.log](backend/target/t163-resumed-probes.log)，不是环境问题。
5. 已修为停用先持账号 S，阻止登录/刷新签发，同时允许在途业务完成账号外键写入；交接及会话撤销后才以 `FOR UPDATE NOWAIT` 升级账号锁并落停用事实。不能立即升级时返回 409001，整笔业务、交接、会话和必要审计回滚；冲突不等于撤权成功。专项同时验证在途待办确认后停用成功，以及持有额外账号 S 时整笔回滚、释放锁后显式重试成功。

固定角色行串行化会限制权限变更吞吐；本轮未进行容量或生产负载测试。结论覆盖本包调用图与实际构造的交错，不把有限测试扩大为所有数据库操作永无死锁。

### 4. 读时过滤及 DEC 边界

市集公开列表与详情共用 `FoodMarketMapper.publicOrganizationBoundary`，活动期要求组织认证 APPROVED_VALID、起止有效期成立；已失效后恢复的旧公开不能静默复活，须有新的人工公开依据。FACT_ENDED / TERMINATED 保留历史最小摘要，不因事后认证变化抹掉历史。招募列表原有组织效力过滤保留。

参与公开 SQL 在 ACTIVE 期校验当前 SUBJECT 与 QUALIFICATION 分别有效、有效期成立、资质门禁 CLEAR、申请重审标志及认证/组织失效游标，结合公开历史保证失效恢复不直接复活旧展示。POST_EVENT 按既有重新确认及授权规则展示客观历史，不因事后认证失效倒写。查询过滤不更新原公开配置、确认标志或版本。

证据：[FoodMarketMapper.xml](backend/src/main/resources/mapper/market/FoodMarketMapper.xml)、[MarketCloseoutMapper.xml](backend/src/main/resources/mapper/closeout/MarketCloseoutMapper.xml)、[RevocationCascadeMySqlIT.java](backend/src/test/java/com/zcx/api/RevocationCascadeMySqlIT.java)。

T153 中统一停止报名、统一撤回市集/商户公开、清理历史孤儿会话和历史市集的做法均未实施。自动状态处理、自动公开恢复及新增管理 API 仍为待规则定夺项。状态编码沿用 STOPPED、WAITING_TO_START、STARTED；READY_TO_START 仍仅是命令。正式 DEC-2C-04/05 和 `docs/01` 未被修改。

本包按明确授权的自动处理清单实施；组织/商户认证入口覆盖事实、原有资格依赖、会话保留和公开读过滤，未新增逐场风险待办/通知，也未扫描历史市集补派责任。上述风险提示扩展不能被本报告描述成已完成。

### 5. 真实 MySQL / HTTP 验证

使用既有 `it` profile、随机端口 Java HTTP、`127.0.0.1:13306/food_market_platform_test`、Redis DB 1、`food-market-platform-test` bucket。启动前 `IsolatedTestDatabaseGuard` 校验目标，测试清理前另强制检查精确库名 `food_market_platform_test`。只清理既有隔离测试库业务夹具，保留固定角色与 Flyway 台账；开发库没有由 Spring/Flyway 接入。

五类入口均走真实 HTTP；账号内部钩子通过测试 profile 内桥接，其他使用正式 API。并发的先行操作在真实 Spring 事务内调用服务并暂缓提交，另一操作走 HTTP；`performance_schema.data_lock_waits` 确认实际 MySQL 等待后才放行，没有用 sleep 冒充互斥证明。到场与待办交错额外覆盖外键锁。

| 验证项 | 专项断言 |
|---|---|
| 成员撤销 | 当前授权和指派结束，旧待办 TRANSFERRED，管理员承接；原通知收件人未改；旧 Access/Refresh 拒绝；其它组织授权未变；同键重放无重复审计；重新授成员不复活旧关系。 |
| 活动授权撤销 | 本场审单指派结束；其它场、现场权限及待办保留；旧会话仍可用；通知仅交接跟进责任；同键重放无新增历史。 |
| 组织认证失效 | 认证事实及历史落库，活动期公开详情 404、列表移除；市集三轴和版本逐字段不变；仍可登录；恢复效力不自动复活；活动后历史仍可展示。 |
| 商户主体 / 资质变化 | 两类真实审核失效均过滤 ACTIVE 展示，原公开状态/确认/版本不变，仍可登录；恢复夹具后须真实准入重检、新 ALLOW 和人工公开才重新展示；POST_EVENT 保留；期限、未来生效和资格门禁负向验证。 |
| 角色撤销 / 停用 | 非平台管理员拒绝；成功时成员及依赖结束、旧会话拒绝；同键重放；空角色不误停用；缺少承接管理员拒绝整笔事务。 |
| 会话竞态 | 角色撤销、账号停用各覆盖与登录/刷新的两种提交顺序；成员撤销另覆盖四种交错。成员撤销后允许的新登录返回 scopeConfirmed=false、无组织上下文，不能读取旧场次，不把新受限登录误算为旧权限复活。 |
| 关系与公开竞态 | 撤成员与授权/指派新增双向交错；组织失效与市集发布双向交错；商户失效与参与公开双向交错；拒绝后无越界发布。 |
| 失败原子性 | 必要审计触发器故障后成员、授权、指派、会话、待办和审计回滚；通知创建故障发生在提交后，撤权仍成功；停用 NOWAIT 冲突整笔回滚。 |

最终命令于 **17:40:23 BUILD SUCCESS**。原始日志为 [t163-final-validation.log](backend/target/t163-final-validation.log)，[t163-evidence-summary.json](backend/target/t163-evidence-summary.json) 由 [t163-collect-evidence.ps1](backend/target/t163-collect-evidence.ps1) 生成，仅统计本次命令开始后写入的 XML，排除旧报告。

| 验证集 | 实际结果 |
|---|---|
| 后端安全 / 单元 / 契约，47 套 | **149/149**，0 失败、0 错误、0 跳过。 |
| RevocationCascadeMySqlIT | **17/17**，0 失败、0 错误、0 跳过；不混入父类 Slice4 测试。 |
| Slice0FullStackMySqlIT | **4/4**，0 失败、0 错误、0 跳过。 |
| Slice2RuntimeMySqlIT | 21 项中 **20 通过、1 跳过**，0 失败、0 错误；跳过 `livePythonAiRetainsCandidatesAndAllowsIndependentDualCertificationAndCorrection`，因 T109_REAL_AI 未启用。 |
| Slice3RuntimeMySqlIT | **14/14**，0 失败、0 错误、0 跳过。 |
| Slice4RuntimeMySqlIT | **16/16**，0 失败、0 错误、0 跳过。 |
| Slice5RuntimeMySqlIT | **11/11**，0 失败、0 错误、0 跳过。 |

IT 合计 **83 项：82 通过、0 失败、0 错误、1 可选外部 AI 跳过**。其中 17 项专项与 65 项其它必测 IT 分开计数；没有将跳过项计为通过。

22 次真实等待分布：`user_account` 12（角色撤销/停用 8、成员撤销 4）、`business_role` 4（授权/指派）、`organizer` 2、`merchant` 2、`food_market` 1、`todo_item` 1。每条等待证据均在先行事务实际提交、后行操作完成后输出。NOWAIT 拒绝是另外的故障原子性用例，不计作等待次数。

命令（PowerShell，凭据仅由既有环境入口载入，不打印）：

```powershell
. ./backend/target/t160-test-env.ps1
mvn -o -B -ntp -f backend/pom.xml -Pit '-Dit.test=RevocationCascadeMySqlIT#cascade*,Slice0FullStackMySqlIT,Slice2RuntimeMySqlIT,Slice3RuntimeMySqlIT,Slice4RuntimeMySqlIT,Slice5RuntimeMySqlIT' verify
```

本轮不启用 `T109_REAL_AI`，其可选外部真实 AI 用例不能算通过。没有重跑前端/live、所有其他 IT、外部邮件提供商或生产负载。营业执照、食品许可证样例哈希分别为 `F100670A...DD92392`、`D3359D80...BFDD6DC`，已核对正确；测试认证恢复有明确 SQL 夹具边界，不冒充完整真实再认证流程。

### 6. 失败和中间结果完整保留

| 日志 | 当轮结果 / 说明 |
|---|---|
| `t163-focused.log` | 前序测试代码编译错误，未取得专项通过。 |
| `t163-focused-2.log` | 12 项快速测试通过；专项 11 项中 3 失败、3 错误。 |
| `t163-focused-3.log` | 12 项快速测试通过；专项 11 项中 1 失败。 |
| `t163-regression-1.log` | 安全 149 项中 2 失败、6 错误，包含上下文装配和旧 mock/夹具同步问题。 |
| `t163-regression-2.log` | 安全 149 通过；IT 78 项中 3 失败、41 错误、1 跳过。 |
| `t163-regression-3.log` | 安全 149 通过；IT 80 项中 14 错误、1 跳过，包含旧隔离夹具清理不足导致的策略唯一键冲突。 |
| `t163-regression-4.log` | 安全 149 通过；IT 80 项中 1 失败、1 跳过，失败为认证恢复后的复核被门禁拒绝。 |
| `t163-resumed-merchant.log` | 接手首次 Maven 被工作区外 `.m2/.locks` 写权限阻止，未执行测试；后续经执行端权限升级机制运行。没有自动审批拒绝遗留。 |
| `t163-resumed-merchant-2.log` | 接手新增断言误用不存在的 Fixture.merchantRef 反射方法，1 项错误；改用按 merchantId 查询。 |
| `t163-resumed-probes.log` | 认证恢复用例通过；新增停用/待办交错复现真实死锁，2 项中 1 错误。 |
| `t163-resumed-locks.log` | 修复后 3/3：停用外键交错、NOWAIT 整笔回滚、成员会话交错通过。 |
| `t163-resumed-regression.log` | 安全 149 通过；IT 83 项中 1 失败、1 跳过。失败为本轮空角色测试错预期 422，实际正确返回项目参数错误 400，已校正断言。 |

前序恢复夹具的核心问题是只恢复效力、保留了审核 REJECTED 结论，真实认证摘要仍不可用。已使恢复夹具同时具备 APPROVED 决定并清除失效原因，新增真实摘要断言；未放宽业务门禁。前述日志均保留，不把最终成功解释为“没有失败”或“所有失败都只是环境问题”。

### 7. 开发库与历史登记

开发库仅使用 MySQL CLI 的显式只读一致性事务，`@@transaction_read_only=1`；元数据另作只读核验。前态沿用 13:44:42 的 [t163-dev-before.json](backend/target/t163-dev-before.json)，17:14:17 接手中途 [t163-dev-at-resume.json](backend/target/t163-dev-at-resume.json) 的 53 表、653 列全字段逐行 SHA-256 汇总完全相同，均为 `C67467873F9FF5D4B3A5AE87FB355F890A1EF45499094BB0A4459FEF206A541B`。

最终 [t163-dev-after.json](backend/target/t163-dev-after.json) 于 **17:40:49.3032909 +08:00** 采集；[t163-dev-comparison.json](backend/target/t163-dev-comparison.json) 核对 **53/53** 表行数与全字段摘要完全相同，总摘要仍为上述 C6746787…06A541B，5 行异常引用及全部字段相同。取证窗口为 **13:44:42.7410332 → 17:40:49.3032909 +08:00**，前态不是事后重建。

[t163-dev-metadata.json](backend/target/t163-dev-metadata.json) 确认含 Flyway 为 **V29、54 表、663 列**，无 session_version。无有效角色且 Refresh 未撤销未过期的账号 **0**；失效组织下相关市集 **20**：10 条 CREATED_NOT_OPEN / OPEN / UNPUBLISHED，10 条 STARTED / STOPPED / UNPUBLISHED。只登记，不执行修复 UPDATE 或历史级联。原摘要脚本对 Flyway 的字符串 MAX 返回 9，实际版本按数值 MAX 核为 29，不改写原始取证文件。

5 行历史 WITHDRAWN / POST_EVENT / MANUAL_CONFIRMATION / merchant_confirmed=1 / version=7 异常保持原状：

```text
pub_0046c68d99763d2f5f69a3a6e7c2fc45
pub_138e8e3aeba520e43f508e17b3124ae8
pub_167d97bb3487071fabde172a29b17d54
pub_38bf6d46edd62dd91af7a5b5e13ba0a3
pub_96bc14bf7fff6054bc60ba62b7181102
```

摘要只证明取证窗口内前后可观察业务数据相同，不声称能排除第三方在窗口中修改后又完全还原的瞬时变化。

### 8. 验收、审查意见与留档

| 验收项 | 结论及边界 |
|---|---|
| 五类撤权入口 | **PASS**，均经真实 HTTP / MySQL；账号钩子经测试桥，不新增生产 API。 |
| 旧 Access / Refresh 即时失效 | **PASS**，账号撤角色、停用、成员撤销与签发/刷新双向交错；以成功撤权事务提交为失效边界。 |
| 锁顺序 | **PASS（本包范围）**，实际死锁已复现并修复；22 次确定性交错通过，NOWAIT 冲突回滚；不声称完成全系统任意交错或负载证明。 |
| 责任交接与审计事务 | **PASS**，TRANSFERRED 留痕、承接管理员校验、通知原收件人保留、审计失败回滚、通知创建失败不回滚。 |
| 读过滤与 DEC 边界 | **PASS**，活动期过滤及恢复不复活；POST_EVENT 历史保留；没有统一自动 STOPPED/WITHDRAWN 或改参加决定/现场事实。 |
| 恢复、重复、隔离 | **PASS**，同键重放无重复历史；重授成员不复活；认证恢复不自动公开；保留其它组织、市集、授权范围及合法会话。 |
| 历史数据 | **PASS**，开发库 53 表全字段摘要一致；0 / 20 当前历史登记及 5 行异常不修复。 |
| 安全及相关 IT | **PASS（必测范围）**，149 安全 + 17 专项 + 65 其它必测 IT；1 项外部 AI 未启用，明确排除。 |
| T163 增量归属 | 输入 377 个源码/资源/测试文件中 **35 修改、0 删除**，新增 **4** 文件，共涉及 **39** 文件（31 生产、8 测试）。接手后修改其中 **15** 文件。所有生产 Controller、配置、迁移哈希与 T163 输入一致；完整清单及最终哈希在结构化汇总。初始清单仅覆盖 backend/src，不把它扩大为工作区全部文件的基线或完整文本 diff 证明。 |
| 留档 | `remediation-log.md` 末尾纯追加 T163 的执行结果和审查意见；原文前缀验签见 [t163-append-verification.json](backend/target/t163-append-verification.json)。 |

新增的 4 文件为 RevocationCascadeMapper Java/XML、RevocationCascadeService、RevocationCascadeMySqlIT。其余为既有服务/Mapper/测试的必要同步，包括成员、邀请、授权、指派新增与撤权共用串行边界，认证摘要读取锁及市集公开有效期校验。没有修改正式业务规则或引入额外产品功能。

本步仅完成第 1 步执行和执行自检。第 2 步 GPT 审查尚未执行；其性质须标为 **GPT 审查（非独立审查，Gemini 独立审查待额度恢复）**。本报告不是独立审查通过证明，不据本步关闭包 4。

## 二、agent 自己加的

没有新增产品功能。为落实已授权验收，在接手时额外补充三项专项验证：成员撤销与会话签发四种交错、停用与待办审计外键交错、停用锁升级冲突整笔回滚；并扩展停用与签发双向交错、重新授成员不复活、空角色拒绝和必要审计回滚断言。

其中停用交错发现的机制缺陷已在本包内修复；所属域内部命令调整用于遵守现有架构合同。新增结构化测试/源码哈希/开发库只读取证脚本均在既有 `backend/target`，不是另建测试工程、环境、自动治理功能或历史修复。
