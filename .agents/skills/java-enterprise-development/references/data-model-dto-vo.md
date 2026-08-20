# Entity、DTO、VO 与对象映射

## 职责与目录

- Entity 是持久化模型；DTO 是输入或应用传输模型；VO 是输出或 View 模型。除非正式 API 合同明确允许，不要直接把 Entity 暴露为响应。
- 默认按职责组织已实际需要的对象：domain/entity/<module>/、domain/dto/<module>/、domain/vo/<module>/、domain/query/<module>/。只有真实职责和收益存在时才创建其他对象目录；不提前创建空层，不机械生成 DTO/VO/BO/DO 全家桶。
- 模块名必须来自稳定业务职责、数据所有权或稳定技术职责，不得来自开发顺序、工单、迭代编号或临时交付标签。
- 新增标准缩写使用全大写：ArticleQueryDTO、ArticleVO。现有项目命名不同且未授权重构时，保持现状。

## Lombok 与字段风险

- 普通 Entity/DO、DTO、VO 默认允许 @Data 生成 Getter/Setter、equals/hashCode 和 toString；不得因为对象可持久化就统一拒绝该默认行为。
- 对包含密码、Token、密钥、认证原件、复杂关联、大对象、继承关系、特殊相等性、Set/Map 键语义或生命周期风险的具体对象，使用 @ToString.Exclude、@EqualsAndHashCode 配置、其他精细 Lombok 或显式实现。
- 显式实现 equals 必须同时实现 hashCode。对象相等性不能替代唯一约束、权限检查、租户隔离或业务状态校验。

## Mapping

- 普通同名、非敏感字段可优先使用项目已有的 Hutool BeanUtil 或其他既有安全实现；如果目标项目没有该依赖，不要未经授权新增依赖。
- 游客公开投影、安全敏感响应、Token/密钥、文件内部对象、跨租户数据、认证/授权事实、同名异义字段和最小披露 VO 必须显式 allowlist mapping。
- MapStruct 不是强制默认。映射只表达真实差异和信息增量，不做全字段盲拷贝、完整对象图复制或 Entity 直接公开。

## 枚举与注释

- 需要稳定编码和展示语义时，默认使用 code 与 desc；项目已有 description 等统一约定时保持一致，不在同一项目混用。
- 在字段、枚举项和公开方法上只写有信息增量的注释，说明单位、可空、权限、脱敏、范围、来源或兼容语义；不要堆无信息 Javadoc。
