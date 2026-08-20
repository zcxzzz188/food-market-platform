# MyBatis、MyBatis-Plus、Mapper 与分页

## 适用条件

- 仅当项目真实采用 MyBatis 或 MyBatis-Plus，且任务涉及持久化、映射、SQL 或分页时应用本引用。
- 如果项目正式采用 JPA、其他 ORM 或其他持久化方案，遵守项目合同；不得因为本引用迁移技术栈或新增依赖。

## Mapper 与映射

- 简单 CRUD、单表普通条件和语义短的稳定查询可使用项目已有的 BaseMapper<T>、LambdaQueryWrapper 或等价 API。
- 跨表、复杂聚合/投影、动态条件、锁、历史查询、精确列集、并发控制或 Wrapper 会降低可读性的场景使用 Mapper XML 或显式 SQL；不要为了“全用 Wrapper”牺牲可审查性。
- 读取依赖、配置、实体、Mapper、XML 和测试，确认版本、扫描、命名、主键、枚举、TypeHandler 和自动映射；不得从框架惯例猜测项目事实。
- 仅在存在真实列名、表名、主键、TypeHandler 或类型转换差异时写映射注解或 resultMap。不要机械给每个字段加 @TableField、给每个实体加 @TableName 或重复已验证的全局主键策略。
- SQL 列出实际需要的列，禁止 SELECT *；值使用参数绑定；无法绑定的表名、列名、排序方向只允许来自受控白名单。先应用项目要求的数据范围和授权过滤，再排序、分页和计数。
- 防止 N+1、无条件全量 JOIN、全量对象图和越权投影；复杂 SQL 的 count、锁、分页和并发语义必须可见并有对应测试。

## 默认分页

仅在同时满足以下条件时采用默认分页：项目使用 MyBatis/MyBatis-Plus、没有已批准的其他分页合同、用户没有指定其他方案。此时默认候选实现为 PageHelper：

- 分页输入属于具体业务查询 DTO，例如 ItemQueryDTO；不要创建通用 PageDTO。
- 默认 pageNum = 1、pageSize = 10，最大 pageSize = 100；对非正数、超限和不一致参数做明确校验。
- 分页输出属于具体业务 VO，例如 ItemListVO，包含业务所需的 records、total、pageNum、pageSize、pages 等字段；不要创建通用 PageVO 或 PageResult。
- PageHelper 的 Page、PageInfo 只作为内部实现细节，不直接作为正式 API response model。
- 不要对同一查询同时套 PageHelper 和 MyBatis-Plus pagination interceptor，除非项目正式架构明确分层且有真实验证。

如果项目已经正式采用 cursor pagination 或其他合同，Skill 不得自行改成 PageHelper。
