---
name: java-enterprise-development
description: "在 Java 企业项目中按当前项目合同和真实技术栈实施、重构或只读审查后端代码、测试、持久化、安全与相关配置时使用；统一提供可复用的中国 Java 企业项目表达规范，并按需加载对应 references，不用于普通文档、纯前端或与 Java 无关的任务。"
---

# Java 企业级开发

## 执行原则

- 将本 Skill 作为跨项目的通用默认规范，不把任何具体业务、角色、表、状态机、迭代批次或项目临时事实写入 Skill。
- 先保护业务正确性，再统一代码表达。简洁不等于删除事务、授权、租户隔离、审计、幂等、并发控制、历史、校验、错误归一化、安全边界或测试。
- 只在当前任务需要时读取 references；不要把全部规范一次性加载到上下文。
- 不因 Skill 的默认技术偏好新增依赖、迁移框架、改变目录架构或替换持久化、认证、分页方案。

## 优先级

按以下顺序解决冲突：

1. 用户当前明确指令。
2. 当前项目已正式批准或冻结的业务与技术合同。
3. 当前项目自己的 AGENTS.md、instructions、Java coding standard 与 decisions。
4. 本 Skill 的通用默认规范。
5. 模型自身偏好。

项目合同提供 CORRECTNESS，旧项目或示例风格最多提供 STYLE。如果冲突，保留正确性并报告冲突；不得为了统一风格改写已批准事实。

## 执行前门禁

1. 识别项目根、任务目标、允许修改文件、禁止操作以及构建、测试、启动和 Git 权限。
2. 定向查看根目录及相关子目录的 AGENTS.md、instructions、正式标准和 decisions；缺失或冲突时停止受影响部分。
3. 确认当前任务实际使用的 JDK、框架、持久化、数据库、安全和测试技术；不猜版本、配置、业务规则或秘密。
4. 选择一个工作模式，并只加载对应层的 references。
5. 建立输入、HEAD 和 dirty-state 归属；保护任务开始前已有改动，只报告本轮改动。

读取范围以最小充分证据为限。缺少正式依据、工作区异常、任务越界或无法确认的必要事实时，停止相关实现并报告 NOT_VERIFIED，不得猜测或扩大扫描碰运气。

## 工作模式

只执行用户要求的模式：

- IMPLEMENT：按项目合同实现新功能或修复；先核对事实，再实现、测试和报告。
- REFACTOR：保持正式业务语义、API、数据库、安全和外部行为不变，只消除风格漂移、冗余或职责混杂；读取 migration-refactor.md。
- REVIEW：只读审查，不修改文件；给出代码证据、风险、验证边界，并区分 OWNED_DEFECT、UPSTREAM_BLOCKER 与 NOT_VERIFIED。

不得把“风格重构”当作修改业务合同的授权。没有明确模式时，不自行扩展范围。

## Reference 路由

所有 Java 任务先读取 project-adoption.md 和 code-style.md，再按实际任务选择：

| 任务 | 追加读取 |
| --- | --- |
| Controller、HTTP API、请求校验 | api-controller.md；错误或安全边界需要时加 exception-security.md |
| Service、用例编排、事务 | service-application.md |
| Entity、DTO、VO、对象映射 | data-model-dto-vo.md |
| MyBatis/MyBatis-Plus、Mapper、SQL、分页 | persistence-mybatis.md |
| Schema、迁移、约束、历史、并发 | database-integrity.md |
| 异常、授权、租户范围、敏感信息、日志 | exception-security.md |
| 测试、构建、Lint、静态检查 | testing-quality.md |
| 重构或迁移 | migration-refactor.md 加上实际修改层对应的 reference |
| AI/LLM、Agent、Prompt、模型输出、Java ↔ AI Service、AI 辅助业务判断、AI 代码生成边界 | ai-change-boundaries.md |

普通 CRUD、Controller、Service、Mapper 任务不得因为 Skill 存在 AI reference 而自动加载 ai-change-boundaries.md。

只加载当前项目实际采用技术对应的规则。项目若正式采用 JPA、其他 ORM 或其他分页合同，遵守项目事实，不把 MyBatis 或 PageHelper 强加进去。

## 变更与验证

- 普通 Controller 保持薄层，业务规则和事务进入 Service/Application；使用明确的 DTO、VO、错误码和返回类型。
- 新增规则必须有真实项目依据；不得把 Mock、静态配置、进程退出码或直接探针冒充真实依赖验证。
- 对代码修改执行与风险相称的编译、测试和安全/持久化验证；失败后停止，不修改范围外基础设施来绕过门禁。
- scripts/validate-skill.ps1 只读验证本 Skill bundle；scripts/check-java-style.ps1 只读扫描用户指定的 Java 路径，不能替代语义 REVIEW。
- 报告实际文件、命令、证据、失败原因和未验证边界；不执行 Git 暂存、提交、重置、恢复、清理或安装本 Skill。
