# Java 通用代码表达

## 命名与控制流

- 类、接口、枚举使用 UpperCamelCase；方法、参数、字段和局部变量使用 lowerCamelCase；常量使用语义完整的 UPPER_SNAKE_CASE。
- 新增 DTO、VO 缩写保持全大写，例如 ItemQueryDTO、ItemVO；不要新增 ItemDto 或 ItemVo。现有项目已有其他命名时，遵守项目规则，不擅自批量重命名。
- 包名使用小写英文并表达稳定业务职责、数据所有权或稳定技术职责；不要用开发顺序、工单或迭代编号命名生产 package。
- 覆盖方法写 @Override；包装类型按值比较使用 equals 或 Objects.equals；金额使用 BigDecimal 或明确精度的整数。
- 新代码使用花括号和清晰的 early return；switch 提供 default，刻意贯穿时说明原因。不要捕获运行时异常控制正常流程，不在 finally 返回，不使用 e.printStackTrace()。
- 默认使用显式类型。var、Stream、Optional 和函数式写法只在提升可读性或确有边界价值时采用，不为形式统一强推。

## 简洁与真实差异

- 只表达业务语义、真实配置差异和必要边界；不要机械增加构造器、包装类、设计模式、Javadoc、校验注解或未来扩展接口。
- 普通数据对象默认允许 Lombok @Data 生成 Getter/Setter、equals/hashCode 和 toString。存在敏感输出、复杂关联、大对象、特殊相等性、继承、Set/Map 键语义或生命周期风险时，针对具体对象使用精细 Lombok 配置或显式实现。
- 显式实现 equals 时同时实现 hashCode。对象相等性不能替代数据库唯一约束、业务校验、授权或数据范围隔离。
- 新代码优先使用 java.time，禁止默认新增 java.util.Date；具体类型、时区和序列化语义服从项目的数据库与 API 合同。不得为了风格强行把既有时间合同改掉。

## 目录与技术中立

- 遵守项目已经批准的模块边界。默认只在真实需要时使用 controller、service、service/impl、mapper、domain/entity、domain/dto、domain/vo、exception、constants、enums、utils、config、aspect 和 security 等职责目录。
- 不因为本 Skill 描述了 Spring、MyBatis、JPA、Redis 或其他技术就新增依赖或改变架构；先读取项目真实技术栈和正式决定。
- 任何风格规则都不得删除事务、授权、租户隔离、审计、幂等、并发控制、历史、校验、安全边界或测试。
