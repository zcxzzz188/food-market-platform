# 开发库数据库结构与字段

## 1. 总览与差异说明

| 项目 | 实测值 |
|---|---|
| 数据库 | <code>food_market_platform</code> |
| 连接入口 | <code>127.0.0.1:13306</code>（现有开发库；结构导出仅执行 SELECT） |
| MySQL 版本 | <code>8.4.11</code> |
| Flyway 当前版本 | V28（28 条版本迁移均成功） |
| 基础表总数 | 53（含 flyway_schema_history） |
| 字段总数 | 652 |
| 索引总数 | 273（含主键、唯一键与普通索引） |
| 外键总数 | 126 |
| CHECK 约束总数 | 172 |
| 视图总数 | 0 |
| 导出时间 | 2026-12-08 07:11:58.014464 UTC（数据库时间；会话时区 SYSTEM） |
| 执行任务与模型 | T151 第 2 步；GPT；实际执行模型及实际生效档位：执行端未提供 |

**迁移与实库差异说明**：本地 V1–V28 与 Flyway 登记版本及 checksum 校验通过，当前 V28。以 T150 的 V22 实测 58 表 / 704 列为基线，按 V23–V28 的删除、合并、新增与重命名逐项构造预期字段集合，与实库 53 表 / 652 列全量对比，差异为 0。未另建空库重演迁移。以下类型、默认值、索引、外键和 CHECK 均直接取自 information_schema。

**导出口径**：仅执行只读 SELECT，不输出账号数据、口令或密钥值。默认值为 SQL NULL 时写 `NULL`；非 NULL 默认值以 JSON 字符串保留原值。空注释照实留空，不补写业务含义。字段、复合索引与外键列序按元数据顺序。

**抽查**：`food_market` 为 29 列，`slice1_*` 为 0 列；`todo_item` 为 17 列；`user_account` 为 11 列。

## 2. 逐表结构

### account_role

| 表属性 | 值 |
|---|---|
| 表名 | <code>account_role</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 6 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>account_role_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>role_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>effective_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>revoked_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_account_role_role</code> | <code>role_id</code> | BTREE |
| 普通索引 | <code>ix_account_role_account_effective</code> | <code>account_id</code>, <code>effective_at</code>, <code>revoked_at</code>, <code>role_id</code> | BTREE |
| 普通索引 | <code>ix_account_role_account_id</code> | <code>account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>account_role_id</code> | BTREE |
| 唯一键 | <code>uq_account_role_grant</code> | <code>account_id</code>, <code>role_id</code>, <code>effective_at</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_account_role_account</code> | <code>account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_account_role_role</code> | <code>role_id</code> | <code>business_role</code> (<code>role_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### activity_application

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_application</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 29 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>application_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>merchant_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>current_marker</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>current_slot</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when `current_marker` then 1 else NULL end)</code> |  |
| <code>status_code</code> | <code>varchar(48)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>resume_status_code</code> | <code>varchar(48)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>reassessment_code</code> | <code>varchar(48)</code> | NO | <code>"CLEAR"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>merchant_type_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>material_version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>review_round</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>review_accepted</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>special_required</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>special_satisfied</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>subject_cursor</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>qualification_cursor</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>organizer_cursor</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>market_basis_hash</code> | <code>char(64)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>certification_basis_hash</code> | <code>char(64)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>material_basis_hash</code> | <code>char(64)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>relied_material_codes</code> | <code>varchar(600)</code> | NO | <code>"[]"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>accepted_policy_version</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>correction_due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>submitted_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>application_ref</code> | <code>application_ref</code> | BTREE |
| 普通索引 | <code>fk_admission_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>ix_activity_app_market_status_created</code> | <code>market_id</code>, <code>status_code</code>, <code>created_at</code> | BTREE |
| 普通索引 | <code>ix_admission_merchant</code> | <code>merchant_id</code>, <code>application_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>application_id</code> | BTREE |
| 唯一键 | <code>uq_admission_current</code> | <code>market_id</code>, <code>merchant_id</code>, <code>current_slot</code> | BTREE |
| 唯一键 | <code>uq_admission_scope</code> | <code>application_id</code>, <code>organizer_id</code>, <code>market_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_admission_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_admission_merchant</code> | <code>merchant_id</code> | <code>merchant</code> (<code>merchant_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_admission_status</code> | <code>(`status_code` in (_utf8mb4\'DRAFT\',_utf8mb4\'SUBMITTED\',_utf8mb4\'REVIEWING\',_utf8mb4\'CORRECTION_REQUIRED\',_utf8mb4\'SPECIAL_PENDING\',_utf8mb4\'READY\',_utf8mb4\'DECIDED\',_utf8mb4\'PAUSED_CERTIFICATION\',_utf8mb4\'WAITING_MERCHANT_CONFIRMATION\',_utf8mb4\'WAITING_ORGANIZER_RECHECK\',_utf8mb4\'PAUSED_ORGANIZER\',_utf8mb4\'REVIEW_REQUIRED\',_utf8mb4\'WITHDRAWN\',_utf8mb4\'ENDED_ACTIVITY\'))</code> | YES |
| <code>ck_admission_version</code> | <code>((`version` &gt;= 0) and (`material_version` &gt;= 0) and (`review_round` &gt;= 0))</code> | YES |

### activity_application_material

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_application_material</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 9 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>activity_material_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>material_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>material_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>material_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>summary_text</code> | <code>varchar(2000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>certification_check_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>submitted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_activity_material_actor</code> | <code>submitted_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_activity_material_check</code> | <code>application_id</code>, <code>certification_check_id</code> | BTREE |
| 唯一键 | <code>material_ref</code> | <code>material_ref</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>activity_material_id</code> | BTREE |
| 唯一键 | <code>uq_activity_material_version</code> | <code>application_id</code>, <code>material_code</code>, <code>material_version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_activity_material_actor</code> | <code>submitted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_activity_material_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |
| <code>fk_activity_material_check</code> | <code>application_id</code>, <code>certification_check_id</code> | <code>application_certification_check</code> (<code>application_id</code>, <code>certification_check_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_activity_material_code</code> | <code>(`material_code` in (_utf8mb4\'MAT-ACT-001\',_utf8mb4\'MAT-ACT-002\',_utf8mb4\'MAT-ACT-003\',_utf8mb4\'MAT-ACT-004\',_utf8mb4\'MAT-ACT-005\',_utf8mb4\'MAT-ACT-006\',_utf8mb4\'MAT-ACT-007\',_utf8mb4\'MAT-ACT-008\',_utf8mb4\'MAT-ACT-009\',_utf8mb4\'MAT-ACT-010\'))</code> | YES |
| <code>ck_activity_material_snapshot</code> | <code>((`material_code` = _utf8mb4\'MAT-ACT-003\') = (`certification_check_id` is not null))</code> | YES |
| <code>ck_activity_material_version</code> | <code>(`material_version` &gt; 0)</code> | YES |

### activity_application_publication_consent

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_application_publication_consent</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>consent_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>consent_granted</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>allow_merchant_name</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>allow_booth_name</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>authorized_merchant_display_name</code> | <code>varchar(200)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>purpose_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>active_period_scope_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>post_event_scope_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>consented_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>withdrawn_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>withdraw_reason</code> | <code>varchar(1000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 主键 | <code>PRIMARY</code> | <code>consent_id</code> | BTREE |
| 唯一键 | <code>uq_application_pub_consent_app</code> | <code>application_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_application_pub_consent_app</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_application_pub_consent_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### activity_application_state_transition

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_application_state_transition</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>transition_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>history_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>decision_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>state_dimension_code</code> | <code>varchar(24)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>from_state_code</code> | <code>varchar(48)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>to_state_code</code> | <code>varchar(48)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>reason_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>affected_scope</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_admission_transition_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>fk_admission_transition_decision</code> | <code>application_id</code>, <code>decision_id</code> | BTREE |
| 唯一键 | <code>history_ref</code> | <code>history_ref</code> | BTREE |
| 普通索引 | <code>ix_admission_transition</code> | <code>application_id</code>, <code>transition_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>transition_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_admission_transition_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_admission_transition_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |
| <code>fk_admission_transition_decision</code> | <code>application_id</code>, <code>decision_id</code> | <code>participation_decision</code> (<code>application_id</code>, <code>participation_decision_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_admission_transition_dimension</code> | <code>(`state_dimension_code` in (_utf8mb4\'APPLICATION\',_utf8mb4\'DECISION_EFFECT\'))</code> | YES |

### activity_material_file_link

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_material_file_link</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 4 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>activity_material_file_link_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>activity_material_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>file_metadata_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_activity_file_metadata</code> | <code>file_metadata_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>activity_material_file_link_id</code> | BTREE |
| 唯一键 | <code>uq_activity_file_link</code> | <code>activity_material_id</code>, <code>file_metadata_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_activity_file_material</code> | <code>activity_material_id</code> | <code>activity_application_material</code> (<code>activity_material_id</code>) | NO ACTION | NO ACTION |
| <code>fk_activity_file_metadata</code> | <code>file_metadata_id</code> | <code>file_metadata</code> (<code>file_metadata_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### activity_review

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_review</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 16 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>material_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>relied_material_codes</code> | <code>varchar(600)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>activity_review_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>review_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>review_round</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>conclusion_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>location_match</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>time_match</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>projects_match</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>affected_scope</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>reason_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>reviewer_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>assignment_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_activity_review_actor</code> | <code>reviewer_account_id</code> | BTREE |
| 普通索引 | <code>fk_activity_review_application</code> | <code>application_id</code> | BTREE |
| 普通索引 | <code>fk_activity_review_assignment</code> | <code>assignment_ref</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>activity_review_id</code> | BTREE |
| 唯一键 | <code>review_ref</code> | <code>review_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_activity_review_actor</code> | <code>reviewer_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_activity_review_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |
| <code>fk_activity_review_assignment</code> | <code>assignment_ref</code> | <code>activity_reviewer_assignment</code> (<code>assignment_ref</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_activity_review_conclusion</code> | <code>(`conclusion_code` in (_utf8mb4\'READY\',_utf8mb4\'SPECIAL_REQUIRED\',_utf8mb4\'CORRECTION_REQUIRED\'))</code> | YES |
| <code>ck_activity_review_matches</code> | <code>(((`location_match` is null) or (`location_match` in (_utf8mb4\'MATCH\',_utf8mb4\'MISMATCH\',_utf8mb4\'UNCLEAR\'))) and ((`time_match` is null) or (`time_match` in (_utf8mb4\'MATCH\',_utf8mb4\'MISMATCH\',_utf8mb4\'UNCLEAR\'))) and ((`projects_match` is null) or (`projects_match` in (_utf8mb4\'MATCH\',_utf8mb4\'MISMATCH\',_utf8mb4\'UNCLEAR\'))))</code> | YES |

### activity_reviewer_assignment

| 表属性 | 值 |
|---|---|
| 表名 | <code>activity_reviewer_assignment</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>assignment_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>assignment_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_member_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>assigned_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>ended_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>is_current</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>current_unique_marker</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when (`is_current` = true) then 1 else NULL end)</code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>assigned_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>change_reason</code> | <code>varchar(500)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_assignment_assigned_by</code> | <code>assigned_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_assignment_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>fk_assignment_member</code> | <code>organizer_member_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>ix_reviewer_assignment_member</code> | <code>organizer_member_id</code>, <code>assigned_at</code> | BTREE |
| 普通索引 | <code>ix_reviewer_assignment_scope</code> | <code>organizer_id</code>, <code>market_id</code>, <code>is_current</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>assignment_id</code> | BTREE |
| 唯一键 | <code>uq_assignment_current</code> | <code>market_id</code>, <code>current_unique_marker</code> | BTREE |
| 唯一键 | <code>uq_assignment_ref</code> | <code>assignment_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_assignment_assigned_by</code> | <code>assigned_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_assignment_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_assignment_member</code> | <code>organizer_member_id</code>, <code>organizer_id</code> | <code>organizer_member</code> (<code>organizer_member_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_assignment_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_assignment_current_state</code> | <code>((`is_current` = false) or (`ended_at` is null))</code> | YES |
| <code>ck_assignment_ref_format</code> | <code>regexp_like(`assignment_ref`,_utf8mb4\'^asg_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_assignment_time_order</code> | <code>((`ended_at` is null) or (`ended_at` &gt;= `assigned_at`))</code> | YES |
| <code>ck_assignment_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### ai_assistance_result

| 表属性 | 值 |
|---|---|
| 表名 | <code>ai_assistance_result</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 9 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>ai_assistance_result_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>ai_processing_task_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>provider_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>candidate_result_json</code> | <code>json</code> | YES | NULL |  |  | <code></code> |  |
| <code>confidence</code> | <code>decimal(5,4)</code> | YES | NULL |  |  | <code></code> |  |
| <code>failure_reason</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>is_unverified</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>is_unofficial_simulation</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>generated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_ai_assistance_result_task_history</code> | <code>ai_processing_task_id</code>, <code>generated_at</code>, <code>ai_assistance_result_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>ai_assistance_result_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_ai_assistance_result_task</code> | <code>ai_processing_task_id</code> | <code>ai_processing_task</code> (<code>ai_processing_task_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_ai_assistance_confidence</code> | <code>((`confidence` is null) or ((`confidence` &gt;= 0) and (`confidence` &lt;= 1)))</code> | YES |
| <code>ck_ai_assistance_json</code> | <code>((`candidate_result_json` is null) or json_valid(`candidate_result_json`))</code> | YES |
| <code>ck_ai_assistance_unverified</code> | <code>((`is_unverified` = 1) or (`is_unofficial_simulation` = 0))</code> | YES |

### ai_processing_task

| 表属性 | 值 |
|---|---|
| 表名 | <code>ai_processing_task</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 13 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>ai_processing_task_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>task_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>certification_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>task_type_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>task_status_code</code> | <code>varchar(40)</code> | NO | <code>"NOT_EXECUTED"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>created_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>started_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>completed_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>failure_reason</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>certification_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_ai_task_creator</code> | <code>created_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_ai_task_cert</code> | <code>certification_id</code>, <code>task_status_code</code>, <code>created_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>ai_processing_task_id</code> | BTREE |
| 唯一键 | <code>uq_ai_task_ref</code> | <code>task_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_ai_task_cert</code> | <code>certification_id</code> | <code>merchant_certification</code> (<code>certification_id</code>) | NO ACTION | NO ACTION |
| <code>fk_ai_task_creator</code> | <code>created_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_ai_task_ref_format</code> | <code>regexp_like(`task_ref`,_ascii\'^ai_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_ai_task_status</code> | <code>(`task_status_code` in (_ascii\'NOT_EXECUTED\',_ascii\'RUNNING\',_ascii\'EXTRACTION_SUCCEEDED\',_ascii\'LOW_CONFIDENCE\',_ascii\'FAILED\',_ascii\'UNRECOGNIZED\',_ascii\'CONFLICT\',_ascii\'PENDING_MANUAL\',_ascii\'CORRECTED\',_ascii\'TRANSFERRED_TO_HUMAN\'))</code> | YES |
| <code>ck_ai_task_time_order</code> | <code>((`completed_at` is null) or (`started_at` is null) or (`started_at` &lt;= `completed_at`))</code> | YES |
| <code>ck_ai_task_type</code> | <code>(`task_type_code` in (_ascii\'OCR_EXTRACTION\',_ascii\'STRUCTURED_EXTRACTION\',_ascii\'RULE_ASSISTANCE\',_ascii\'NON_OFFICIAL_SIMULATION\'))</code> | YES |
| <code>ck_ai_task_version</code> | <code>((`certification_version` &gt; 0) and (`version` &gt;= 0))</code> | YES |

### ai_task_input

| 表属性 | 值 |
|---|---|
| 表名 | <code>ai_task_input</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 4 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>ai_task_input_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>ai_processing_task_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>merchant_material_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_ai_task_input_material</code> | <code>merchant_material_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>ai_task_input_id</code> | BTREE |
| 唯一键 | <code>uq_ai_task_input_material</code> | <code>ai_processing_task_id</code>, <code>merchant_material_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_ai_task_input_material</code> | <code>merchant_material_id</code> | <code>merchant_certification_material</code> (<code>merchant_material_id</code>) | NO ACTION | NO ACTION |
| <code>fk_ai_task_input_task</code> | <code>ai_processing_task_id</code> | <code>ai_processing_task</code> (<code>ai_processing_task_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### application_certification_check

| 表属性 | 值 |
|---|---|
| 表名 | <code>application_certification_check</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 10 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>certification_check_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>check_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>checkpoint_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>subject_certification_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>qualification_certification_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>summary_json</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>activity_basis_json</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>checked_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>checked_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>check_ref</code> | <code>check_ref</code> | BTREE |
| 普通索引 | <code>fk_check_actor</code> | <code>checked_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>certification_check_id</code> | BTREE |
| 唯一键 | <code>uq_check_application</code> | <code>application_id</code>, <code>certification_check_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_check_actor</code> | <code>checked_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_check_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_check_checkpoint</code> | <code>(`checkpoint_code` in (_utf8mb4\'SUBMISSION\',_utf8mb4\'REVIEW\',_utf8mb4\'DECISION\',_utf8mb4\'BEFORE_EXECUTION\'))</code> | YES |
| <code>ck_check_versions</code> | <code>((`subject_certification_version` &gt; 0) and (`qualification_certification_version` &gt; 0))</code> | YES |

### audit_log

| 表属性 | 值 |
|---|---|
| 表名 | <code>audit_log</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 22 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>audit_log_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>audit_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>event_key</code> | <code>varchar(128)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>actor_kind_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>actor_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>actor_role_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>action_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>target_type_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>target_ref</code> | <code>varchar(128)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>result_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>request_id</code> | <code>varchar(128)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>idempotency_scope</code> | <code>varchar(128)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>idempotency_key_hash</code> | <code>char(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>request_fingerprint</code> | <code>char(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>result_resource_type</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>result_resource_ref</code> | <code>varchar(128)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_audit_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>ix_audit_actor_time</code> | <code>actor_account_id</code>, <code>occurred_at</code> | BTREE |
| 普通索引 | <code>ix_audit_result_time</code> | <code>result_code</code>, <code>occurred_at</code> | BTREE |
| 普通索引 | <code>ix_audit_scope_time</code> | <code>organizer_id</code>, <code>market_id</code>, <code>occurred_at</code> | BTREE |
| 普通索引 | <code>ix_audit_target_time</code> | <code>target_type_code</code>, <code>target_ref</code>, <code>occurred_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>audit_log_id</code> | BTREE |
| 唯一键 | <code>uq_audit_event_key</code> | <code>event_key</code> | BTREE |
| 唯一键 | <code>uq_audit_idempotency</code> | <code>idempotency_scope</code>, <code>idempotency_key_hash</code> | BTREE |
| 唯一键 | <code>uq_audit_ref</code> | <code>audit_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_audit_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_audit_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_audit_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_audit_actor_kind</code> | <code>(`actor_kind_code` in (_utf8mb4\'HUMAN\',_utf8mb4\'SYSTEM\',_utf8mb4\'AI\'))</code> | YES |
| <code>ck_audit_event_time</code> | <code>(`occurred_at` &lt;= `created_at`)</code> | YES |
| <code>ck_audit_idempotency_pair</code> | <code>(((`idempotency_scope` is null) and (`idempotency_key_hash` is null)) or ((`idempotency_scope` is not null) and (`idempotency_key_hash` is not null)))</code> | YES |
| <code>ck_audit_ref_format</code> | <code>regexp_like(`audit_ref`,_utf8mb4\'^aud_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_audit_scope_pair</code> | <code>((`market_id` is null) or (`organizer_id` is not null))</code> | YES |

### auth_refresh_token

| 表属性 | 值 |
|---|---|
| 表名 | <code>auth_refresh_token</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 13 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>auth_refresh_token_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>token_jti</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>token_family_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>token_hash</code> | <code>char(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>issued_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>expires_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>revoked_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>replaced_by_token_jti</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>revoke_reason_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_auth_refresh_account</code> | <code>account_id</code>, <code>issued_at</code> | BTREE |
| 普通索引 | <code>ix_auth_refresh_family</code> | <code>token_family_ref</code>, <code>revoked_at</code>, <code>expires_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>auth_refresh_token_id</code> | BTREE |
| 唯一键 | <code>uq_auth_refresh_hash</code> | <code>token_hash</code> | BTREE |
| 唯一键 | <code>uq_auth_refresh_jti</code> | <code>token_jti</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_auth_refresh_account</code> | <code>account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_auth_refresh_family_format</code> | <code>regexp_like(`token_family_ref`,_utf8mb4\'^fam_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_auth_refresh_jti_format</code> | <code>regexp_like(`token_jti`,_utf8mb4\'^jti_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_auth_refresh_revoke_order</code> | <code>((`revoked_at` is null) or (`revoked_at` &gt;= `issued_at`))</code> | YES |
| <code>ck_auth_refresh_time_order</code> | <code>(`issued_at` &lt; `expires_at`)</code> | YES |
| <code>ck_auth_refresh_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### business_role

| 表属性 | 值 |
|---|---|
| 表名 | <code>business_role</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 6 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>role_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>role_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>role_name</code> | <code>varchar(128)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>is_effective</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 主键 | <code>PRIMARY</code> | <code>role_id</code> | BTREE |
| 唯一键 | <code>uq_business_role_role_code</code> | <code>role_code</code> | BTREE |

#### 外键

无外键。

#### CHECK 约束

无 CHECK 约束。

### file_metadata

| 表属性 | 值 |
|---|---|
| 表名 | <code>file_metadata</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>file_metadata_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>owner_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>object_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>object_key</code> | <code>varchar(512)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>object_mime</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>object_size_bytes</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>object_sha256</code> | <code>char(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>lifecycle_status_code</code> | <code>varchar(32)</code> | NO | <code>"UNBOUND"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>idx_file_metadata_sha256</code> | <code>object_sha256</code> | BTREE |
| 普通索引 | <code>ix_file_metadata_owner</code> | <code>owner_account_id</code>, <code>lifecycle_status_code</code>, <code>file_metadata_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>file_metadata_id</code> | BTREE |
| 唯一键 | <code>uq_file_metadata_ref</code> | <code>object_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_file_metadata_owner</code> | <code>owner_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_file_metadata_lifecycle</code> | <code>(`lifecycle_status_code` in (_ascii\'UNBOUND\',_ascii\'BOUND\',_ascii\'ACCESSIBLE\',_ascii\'DISPOSED\'))</code> | YES |
| <code>ck_file_metadata_mime</code> | <code>(`object_mime` in (_ascii\'application/pdf\',_ascii\'image/jpeg\',_ascii\'image/png\'))</code> | YES |
| <code>ck_file_metadata_ref_format</code> | <code>regexp_like(`object_ref`,_ascii\'^obj_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_file_metadata_sha256</code> | <code>regexp_like(`object_sha256`,_ascii\'^[0-9a-f]{64}$\')</code> | YES |
| <code>ck_file_metadata_size</code> | <code>(`object_size_bytes` between 1 and 10485760)</code> | YES |
| <code>ck_file_metadata_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_file_metadata_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### flyway_schema_history

| 表属性 | 值 |
|---|---|
| 表名 | <code>flyway_schema_history</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 10 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>installed_rank</code> | <code>int</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>varchar(50)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>description</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>type</code> | <code>varchar(20)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>script</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>checksum</code> | <code>int</code> | YES | NULL |  |  | <code></code> |  |
| <code>installed_by</code> | <code>varchar(100)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>installed_on</code> | <code>timestamp</code> | NO | <code>"CURRENT_TIMESTAMP"</code> |  | DEFAULT_GENERATED | <code></code> |  |
| <code>execution_time</code> | <code>int</code> | NO | NULL |  |  | <code></code> |  |
| <code>success</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>flyway_schema_history_s_idx</code> | <code>success</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>installed_rank</code> | BTREE |

#### 外键

无外键。

#### CHECK 约束

无 CHECK 约束。

### food_market

| 表属性 | 值 |
|---|---|
| 表名 | <code>food_market</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 29 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>market_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>display_name</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>category_code</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>region_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>venue_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>planned_start_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>planned_end_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>fact_started_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>fact_ended_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>lifecycle_status</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_status</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>public_status</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>demo_data_flag</code> | <code>tinyint(1)</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_fee_summary</code> | <code>varchar(1000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>recruitment_operating_conditions</code> | <code>varchar(2000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>recruitment_application_open_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_application_deadline_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_result_expected_summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>recruitment_total_booth_slots</code> | <code>int</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_category_quotas_json</code> | <code>json</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_allowed_merchant_types_json</code> | <code>json</code> | YES | NULL |  |  | <code></code> |  |
| <code>recruitment_mode</code> | <code>varchar(24)</code> | NO | <code>"PUBLIC_AND_INVITE"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>recruitment_invite_token</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>idx_food_market_recruiting</code> | <code>lifecycle_status</code>, <code>application_status</code>, <code>recruitment_mode</code>, <code>region_code</code> | BTREE |
| 普通索引 | <code>idx_food_market_slice1_organizer</code> | <code>organizer_id</code>, <code>lifecycle_status</code>, <code>market_id</code> | BTREE |
| 普通索引 | <code>idx_food_market_slice1_public</code> | <code>public_status</code>, <code>market_id</code> | BTREE |
| 普通索引 | <code>ix_market_created_by</code> | <code>created_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_market_organizer</code> | <code>organizer_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>market_id</code> | BTREE |
| 唯一键 | <code>uq_food_market_id_organizer</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 唯一键 | <code>uq_food_market_invite_token</code> | <code>recruitment_invite_token</code> | BTREE |
| 唯一键 | <code>uq_food_market_ref</code> | <code>market_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_food_market_created_by</code> | <code>created_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_food_market_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_food_market_recruitment_mode</code> | <code>(`recruitment_mode` in (_ascii\'PUBLIC_AND_INVITE\',_ascii\'INVITE_ONLY\'))</code> | YES |
| <code>chk_food_market_recruitment_quotas_json</code> | <code>((`recruitment_category_quotas_json` is null) or json_valid(`recruitment_category_quotas_json`))</code> | YES |
| <code>chk_food_market_recruitment_slots</code> | <code>((`recruitment_total_booth_slots` is null) or (`recruitment_total_booth_slots` &gt; 0))</code> | YES |
| <code>chk_food_market_recruitment_time</code> | <code>((`recruitment_application_open_at` is null) or (`recruitment_application_deadline_at` is null) or (`recruitment_application_open_at` &lt; `recruitment_application_deadline_at`))</code> | YES |
| <code>chk_food_market_recruitment_types_json</code> | <code>((`recruitment_allowed_merchant_types_json` is null) or json_valid(`recruitment_allowed_merchant_types_json`))</code> | YES |
| <code>chk_food_market_slice1_application</code> | <code>((`application_status` is null) or (`application_status` in (_ascii\'NOT_OPEN\',_ascii\'OPEN\',_ascii\'STOPPED\')))</code> | YES |
| <code>chk_food_market_slice1_fact_order</code> | <code>((`fact_started_at` is null) or (`fact_ended_at` is null) or (`fact_started_at` &lt;= `fact_ended_at`))</code> | YES |
| <code>chk_food_market_slice1_lifecycle</code> | <code>((`lifecycle_status` is null) or (`lifecycle_status` in (_ascii\'CREATED_NOT_OPEN\',_ascii\'WAITING_TO_START\',_ascii\'STARTED\',_ascii\'FACT_ENDED\',_ascii\'CANCELED\',_ascii\'TERMINATED\')))</code> | YES |
| <code>chk_food_market_slice1_public</code> | <code>((`public_status` is null) or (`public_status` in (_ascii\'UNPUBLISHED\',_ascii\'PUBLISHED\',_ascii\'WITHDRAWN\')))</code> | YES |
| <code>chk_food_market_slice1_row_presence</code> | <code>((`lifecycle_status` is null) or ((`category_code` is not null) and (`region_code` is not null) and (`planned_start_at` is not null) and (`planned_end_at` is not null) and (`application_status` is not null) and (`public_status` is not null) and (`demo_data_flag` is not null)))</code> | YES |
| <code>chk_food_market_slice1_time_order</code> | <code>((`planned_start_at` is null) or (`planned_end_at` is null) or (`planned_start_at` &lt; `planned_end_at`))</code> | YES |
| <code>ck_food_market_ref_format</code> | <code>regexp_like(`market_ref`,_ascii\'^mkt_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_food_market_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_food_market_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### food_market_application_policy

| 表属性 | 值 |
|---|---|
| 表名 | <code>food_market_application_policy</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 8 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>policy_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>policy_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>condition_codes</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>material_category_codes</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>policy_version</code> | <code>bigint unsigned</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_market_policy_actor</code> | <code>updated_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>policy_id</code> | BTREE |
| 唯一键 | <code>uq_market_application_policy_market</code> | <code>market_id</code> | BTREE |
| 唯一键 | <code>uq_market_policy_ref</code> | <code>policy_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_market_policy_actor</code> | <code>updated_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_policy_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_market_policy_condition_json</code> | <code>json_valid(`condition_codes`)</code> | YES |
| <code>chk_market_policy_material_json</code> | <code>json_valid(`material_category_codes`)</code> | YES |
| <code>chk_market_policy_version</code> | <code>(`policy_version` &gt;= 0)</code> | YES |

### food_market_lifecycle_history

| 表属性 | 值 |
|---|---|
| 表名 | <code>food_market_lifecycle_history</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>history_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>history_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>transition_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>from_lifecycle_status</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>to_lifecycle_status</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>from_application_status</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>to_application_status</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_text</code> | <code>varchar(2000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint unsigned</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>audit_log_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_market_lifecycle_history_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>fk_market_lifecycle_history_audit</code> | <code>audit_log_id</code> | BTREE |
| 普通索引 | <code>idx_market_lifecycle_history_market_time</code> | <code>market_id</code>, <code>occurred_at</code> DESC | BTREE |
| 主键 | <code>PRIMARY</code> | <code>history_id</code> | BTREE |
| 唯一键 | <code>uq_market_lifecycle_history_ref</code> | <code>history_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_market_lifecycle_history_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_lifecycle_history_audit</code> | <code>audit_log_id</code> | <code>audit_log</code> (<code>audit_log_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_lifecycle_history_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### food_market_publication_history

| 表属性 | 值 |
|---|---|
| 表名 | <code>food_market_publication_history</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>history_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>history_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>action_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>from_public_status</code> | <code>varchar(16)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>to_public_status</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_text</code> | <code>varchar(2000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>audit_log_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_market_public_history_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>fk_market_public_history_audit</code> | <code>audit_log_id</code> | BTREE |
| 普通索引 | <code>idx_market_public_history_market_time</code> | <code>market_id</code>, <code>occurred_at</code> DESC | BTREE |
| 主键 | <code>PRIMARY</code> | <code>history_id</code> | BTREE |
| 唯一键 | <code>uq_market_publication_history_ref</code> | <code>history_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_market_public_history_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_public_history_audit</code> | <code>audit_log_id</code> | <code>audit_log</code> (<code>audit_log_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_public_history_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_market_publication_action</code> | <code>(`action_code` in (_ascii\'PUBLISH\',_ascii\'WITHDRAW\'))</code> | YES |
| <code>chk_market_publication_status</code> | <code>(`to_public_status` in (_ascii\'UNPUBLISHED\',_ascii\'PUBLISHED\',_ascii\'WITHDRAWN\'))</code> | YES |

### market_authorization

| 表属性 | 值 |
|---|---|
| 表名 | <code>market_authorization</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 17 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>market_authorization_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>authorization_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_member_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>authorization_scope_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>effective_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>expires_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>revoked_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>is_current</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>current_unique_marker</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when (`is_current` = true) then 1 else NULL end)</code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>granted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>revoked_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>revocation_reason</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_market_auth_granted_by</code> | <code>granted_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_market_auth_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>fk_market_auth_member</code> | <code>organizer_member_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>fk_market_auth_revoked_by</code> | <code>revoked_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_market_auth_member</code> | <code>organizer_member_id</code>, <code>is_current</code>, <code>effective_at</code> | BTREE |
| 普通索引 | <code>ix_market_auth_scope</code> | <code>organizer_id</code>, <code>market_id</code>, <code>is_current</code>, <code>effective_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>market_authorization_id</code> | BTREE |
| 唯一键 | <code>uq_market_auth_current</code> | <code>market_id</code>, <code>organizer_member_id</code>, <code>authorization_scope_code</code>, <code>current_unique_marker</code> | BTREE |
| 唯一键 | <code>uq_market_authorization_ref</code> | <code>authorization_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_market_auth_granted_by</code> | <code>granted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_auth_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_auth_member</code> | <code>organizer_member_id</code>, <code>organizer_id</code> | <code>organizer_member</code> (<code>organizer_member_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_auth_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_market_auth_revoked_by</code> | <code>revoked_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_market_auth_current_state</code> | <code>((`is_current` = false) or (`revoked_at` is null))</code> | YES |
| <code>ck_market_auth_ref_format</code> | <code>regexp_like(`authorization_ref`,_utf8mb4\'^authz_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_market_auth_revoke_order</code> | <code>((`revoked_at` is null) or (`revoked_at` &gt;= `effective_at`))</code> | YES |
| <code>ck_market_auth_scope_code</code> | <code>(`authorization_scope_code` in (_utf8mb4\'APPLICATION_REVIEW_ASSIST\',_utf8mb4\'ONSITE_OPERATION_ASSIST\'))</code> | YES |
| <code>ck_market_auth_time_order</code> | <code>((`expires_at` is null) or (`expires_at` &gt; `effective_at`))</code> | YES |
| <code>ck_market_auth_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### market_closeout

| 表属性 | 值 |
|---|---|
| 表名 | <code>market_closeout</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 5 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>closeout_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>state_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>latest_check_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_closeout_check</code> | <code>latest_check_id</code>, <code>market_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>closeout_id</code> | BTREE |
| 唯一键 | <code>uq_market_closeout_market</code> | <code>market_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_closeout_check</code> | <code>latest_check_id</code>, <code>market_id</code> | <code>market_end_check</code> (<code>check_id</code>, <code>market_id</code>) | NO ACTION | NO ACTION |
| <code>fk_closeout_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_closeout_state</code> | <code>(`state_code` in (_utf8mb4\'END_CHECKING\',_utf8mb4\'NORMAL_COMPLETED\',_utf8mb4\'MINIMAL_ARCHIVED\'))</code> | YES |
| <code>ck_closeout_version</code> | <code>(`version` &gt; 0)</code> | YES |

### market_end_check

| 表属性 | 值 |
|---|---|
| 表名 | <code>market_end_check</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 12 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>check_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>check_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>open_rectifications</code> | <code>int</code> | NO | NULL |  |  | <code></code> |  |
| <code>unhandled_inspections</code> | <code>int</code> | NO | NULL |  |  | <code></code> |  |
| <code>pending_attendance</code> | <code>int</code> | NO | NULL |  |  | <code></code> |  |
| <code>certification_snapshot</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>result_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>reason_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>recorded_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>check_ref</code> | <code>check_ref</code> | BTREE |
| 普通索引 | <code>fk_end_check_actor</code> | <code>actor_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>check_id</code> | BTREE |
| 唯一键 | <code>uq_end_check_scope_id</code> | <code>check_id</code>, <code>market_id</code> | BTREE |
| 唯一键 | <code>uq_end_check_version_id</code> | <code>market_id</code>, <code>version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_end_check_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_end_check_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_end_check_counts</code> | <code>((`open_rectifications` &gt;= 0) and (`unhandled_inspections` &gt;= 0) and (`pending_attendance` &gt;= 0))</code> | YES |
| <code>ck_end_check_result</code> | <code>(`result_code` in (_utf8mb4\'END_CHECKING\',_utf8mb4\'NORMAL_COMPLETED\',_utf8mb4\'MINIMAL_ARCHIVED\'))</code> | YES |

### merchant

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 12 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>merchant_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>merchant_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>merchant_type_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>registration_identity_summary</code> | <code>varchar(500)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>registration_identity_fingerprint</code> | <code>char(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>registration_status_code</code> | <code>varchar(40)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>registration_completed_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>dispute_reason_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_merchant_type_status</code> | <code>merchant_type_code</code>, <code>registration_status_code</code>, <code>merchant_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>merchant_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_account</code> | <code>account_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_ref</code> | <code>merchant_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_account</code> | <code>account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_identity_fingerprint</code> | <code>regexp_like(`registration_identity_fingerprint`,_utf8mb4\'^[0-9a-f]{64}$\')</code> | YES |
| <code>ck_merchant_ref_format</code> | <code>regexp_like(`merchant_ref`,_utf8mb4\'^mer_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_merchant_registration_status</code> | <code>(`registration_status_code` in (_utf8mb4\'IN_PROGRESS\',_utf8mb4\'CORRECTION_REQUIRED\',_utf8mb4\'REGISTRATION_COMPLETED\',_utf8mb4\'IDENTITY_OWNERSHIP_DISPUTED\',_utf8mb4\'MERCHANT_TYPE_REVIEW_REQUIRED\',_utf8mb4\'NOT_ESTABLISHED\'))</code> | YES |
| <code>ck_merchant_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_merchant_type_code</code> | <code>(`merchant_type_code` in (_utf8mb4\'FIXED_FOOD_MERCHANT\',_utf8mb4\'FOOD_STALL\'))</code> | YES |
| <code>ck_merchant_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### merchant_certification

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_certification</code> |
| 表注释 | 商户统一认证表（以cert_kind_code严格区分主体/资质双轨） |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 27 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>certification_id</code> | <code>bigint</code> | NO | NULL | 内部认证主键 | auto_increment | <code></code> |  |
| <code>certification_ref</code> | <code>varchar(64)</code> | NO | NULL | 对外认证引用（scert_* / qcert_*） |  | <code></code> | ascii / ascii_bin |
| <code>merchant_id</code> | <code>bigint</code> | NO | NULL | 所属商户主键 |  | <code></code> |  |
| <code>cert_kind_code</code> | <code>varchar(16)</code> | NO | NULL | 认证轨类型：SUBJECT / QUALIFICATION |  | <code></code> | ascii / ascii_bin |
| <code>certification_version</code> | <code>bigint</code> | NO | NULL | 轨内单调版本号（主体/资质各自独立递增） |  | <code></code> |  |
| <code>current_marker</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> | 当前轨有效版本标记：1当前/0历史 |  | <code></code> |  |
| <code>current_slot</code> | <code>tinyint(1)</code> | YES | NULL | 当前轨唯一槽位（配合merchant_id+cert_kind_code保证双轨独立唯一当前行） | STORED GENERATED | <code>(case when (`current_marker` = 1) then 1 else NULL end)</code> |  |
| <code>current_effect_status_code</code> | <code>varchar(32)</code> | NO | NULL | 当前效力态：NOT_SUBMITTED/APPROVED_VALID/REJECTED/INVALIDATED |  | <code></code> | ascii / ascii_bin |
| <code>process_kind_code</code> | <code>varchar(32)</code> | NO | NULL | 当前办理类型：FIRST/CORRECTION/NORMAL_UPDATE/REAUTHENTICATION |  | <code></code> | ascii / ascii_bin |
| <code>origin_process_kind_code</code> | <code>varchar(32)</code> | YES | NULL | 原始发起类型 |  | <code></code> | ascii / ascii_bin |
| <code>process_status_code</code> | <code>varchar(32)</code> | NO | NULL | 办理进度：IN_REVIEW/CORRECTION_REQUIRED/CLOSED |  | <code></code> | ascii / ascii_bin |
| <code>decision_code</code> | <code>varchar(32)</code> | YES | NULL | 结论码：CORRECTION_REQUIRED/APPROVED/REJECTED |  | <code></code> | ascii / ascii_bin |
| <code>decision_reason</code> | <code>varchar(500)</code> | YES | NULL | 审核结论说明 |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>decided_by_account_id</code> | <code>bigint</code> | YES | NULL | 审核决定账户主键 |  | <code></code> |  |
| <code>decided_at</code> | <code>datetime(6)</code> | YES | NULL | 审核决定时间 |  | <code></code> |  |
| <code>invalidation_reason_code</code> | <code>varchar(32)</code> | YES | NULL | 失效原因：EXPIRED/REVOKED/SUBSTANTIVE_CHANGE |  | <code></code> | ascii / ascii_bin |
| <code>effective_at</code> | <code>datetime(6)</code> | YES | NULL | 效力生效时间 |  | <code></code> |  |
| <code>expires_at</code> | <code>datetime(6)</code> | YES | NULL | 效力到期时间 |  | <code></code> |  |
| <code>subject_applicability_gate_code</code> | <code>varchar(40)</code> | NO | <code>"CLEAR"</code> | 仅QUALIFICATION轨使用：主体失效单向联动门禁态 |  | <code></code> | ascii / ascii_bin |
| <code>subject_gate_changed_at</code> | <code>datetime(6)</code> | YES | NULL | 仅QUALIFICATION轨使用：门禁最近变更时间 |  | <code></code> |  |
| <code>subject_gate_reason_code</code> | <code>varchar(64)</code> | YES | NULL | 仅QUALIFICATION轨使用：门禁变更原因码 |  | <code></code> | ascii / ascii_bin |
| <code>subject_gate_subject_certification_version</code> | <code>bigint</code> | YES | NULL | 仅QUALIFICATION轨使用：触发门禁的主体认证版本号 |  | <code></code> |  |
| <code>subject_gate_last_reviewed_at</code> | <code>datetime(6)</code> | YES | NULL | 仅QUALIFICATION轨使用：人工复核清除门禁时间 |  | <code></code> |  |
| <code>subject_gate_last_reviewed_by_account_id</code> | <code>bigint</code> | YES | NULL | 仅QUALIFICATION轨使用：人工复核清除门禁审核员 |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL | 创建时间 |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL | 更新时间 |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> | 乐观锁版本号 |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_merchant_cert_decider</code> | <code>decided_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_merchant_cert_gate_reviewer</code> | <code>subject_gate_last_reviewed_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_merchant_cert_gate</code> | <code>cert_kind_code</code>, <code>subject_applicability_gate_code</code>, <code>subject_gate_changed_at</code> | BTREE |
| 普通索引 | <code>ix_merchant_cert_kind_status</code> | <code>cert_kind_code</code>, <code>current_effect_status_code</code>, <code>process_status_code</code>, <code>updated_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>certification_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_cert_current</code> | <code>merchant_id</code>, <code>cert_kind_code</code>, <code>current_slot</code> | BTREE |
| 唯一键 | <code>uq_merchant_cert_ref</code> | <code>certification_ref</code> | BTREE |
| 唯一键 | <code>uq_merchant_cert_version</code> | <code>merchant_id</code>, <code>cert_kind_code</code>, <code>certification_version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_cert_decider</code> | <code>decided_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_cert_gate_reviewer</code> | <code>subject_gate_last_reviewed_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_cert_merchant</code> | <code>merchant_id</code> | <code>merchant</code> (<code>merchant_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_cert_current_marker</code> | <code>(`current_marker` in (0,1))</code> | YES |
| <code>ck_merchant_cert_decision</code> | <code>((`decision_code` is null) or (`decision_code` in (_utf8mb4\'CORRECTION_REQUIRED\',_utf8mb4\'APPROVED\',_utf8mb4\'REJECTED\')))</code> | YES |
| <code>ck_merchant_cert_effect</code> | <code>(`current_effect_status_code` in (_utf8mb4\'NOT_SUBMITTED\',_utf8mb4\'APPROVED_VALID\',_utf8mb4\'REJECTED\',_utf8mb4\'INVALIDATED\'))</code> | YES |
| <code>ck_merchant_cert_gate</code> | <code>(`subject_applicability_gate_code` in (_utf8mb4\'CLEAR\',_utf8mb4\'SUBJECT_INVALID_SUSPENDED\',_utf8mb4\'SUBJECT_RECHECK_REQUIRED\'))</code> | YES |
| <code>ck_merchant_cert_gate_details</code> | <code>(((`subject_applicability_gate_code` = _utf8mb4\'CLEAR\') and (`subject_gate_changed_at` is null) and (`subject_gate_reason_code` is null) and (`subject_gate_subject_certification_version` is null)) or ((`subject_applicability_gate_code` &lt;&gt; _utf8mb4\'CLEAR\') and (`subject_gate_changed_at` is not null) and (`subject_gate_reason_code` in (_utf8mb4\'SUBJECT_CERT_INVALIDATED\',_utf8mb4\'SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED\',_utf8mb4\'MANUAL_RECHECK\')) and (`subject_gate_subject_certification_version` is not null)))</code> | YES |
| <code>ck_merchant_cert_gate_review</code> | <code>(((`subject_gate_last_reviewed_at` is null) and (`subject_gate_last_reviewed_by_account_id` is null)) or ((`subject_gate_last_reviewed_at` is not null) and (`subject_gate_last_reviewed_by_account_id` is not null)))</code> | YES |
| <code>ck_merchant_cert_invalidation</code> | <code>((`invalidation_reason_code` is null) or (`invalidation_reason_code` in (_utf8mb4\'EXPIRED\',_utf8mb4\'REVOKED\',_utf8mb4\'SUBSTANTIVE_CHANGE\')))</code> | YES |
| <code>ck_merchant_cert_kind</code> | <code>(`cert_kind_code` in (_utf8mb4\'SUBJECT\',_utf8mb4\'QUALIFICATION\'))</code> | YES |
| <code>ck_merchant_cert_origin_process_kind</code> | <code>((`origin_process_kind_code` is null) or (`origin_process_kind_code` in (_utf8mb4\'FIRST\',_utf8mb4\'NORMAL_UPDATE\',_utf8mb4\'REAUTHENTICATION\')))</code> | YES |
| <code>ck_merchant_cert_process_kind</code> | <code>(`process_kind_code` in (_utf8mb4\'FIRST\',_utf8mb4\'CORRECTION\',_utf8mb4\'NORMAL_UPDATE\',_utf8mb4\'REAUTHENTICATION\'))</code> | YES |
| <code>ck_merchant_cert_process_status</code> | <code>(`process_status_code` in (_utf8mb4\'IN_REVIEW\',_utf8mb4\'CORRECTION_REQUIRED\',_utf8mb4\'CLOSED\'))</code> | YES |
| <code>ck_merchant_cert_ref_format</code> | <code>(((`cert_kind_code` = _utf8mb4\'SUBJECT\') and regexp_like(`certification_ref`,_utf8mb4\'^scert_[0-9a-f]{32}$\')) or ((`cert_kind_code` = _utf8mb4\'QUALIFICATION\') and regexp_like(`certification_ref`,_utf8mb4\'^qcert_[0-9a-f]{32}$\')))</code> | YES |
| <code>ck_merchant_cert_row_time</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_merchant_cert_subject_gate_scope</code> | <code>((`cert_kind_code` = _utf8mb4\'QUALIFICATION\') or ((`subject_applicability_gate_code` = _utf8mb4\'CLEAR\') and (`subject_gate_changed_at` is null) and (`subject_gate_reason_code` is null) and (`subject_gate_subject_certification_version` is null) and (`subject_gate_last_reviewed_at` is null) and (`subject_gate_last_reviewed_by_account_id` is null)))</code> | YES |
| <code>ck_merchant_cert_time_order</code> | <code>((`expires_at` is null) or (`effective_at` is null) or (`effective_at` &lt;= `expires_at`))</code> | YES |
| <code>ck_merchant_cert_version</code> | <code>((`certification_version` &gt; 0) and (`version` &gt;= 0))</code> | YES |

### merchant_certification_material

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_certification_material</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>merchant_material_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>material_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>material_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>material_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>applicability_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>material_status_code</code> | <code>varchar(32)</code> | NO | <code>"SUBMITTED"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>submitted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>submitted_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>manually_confirmed_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>manually_confirmed_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>certification_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_merchant_material_confirmer</code> | <code>manually_confirmed_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_merchant_material_submitter</code> | <code>submitted_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>merchant_material_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_material_ref</code> | <code>material_ref</code> | BTREE |
| 唯一键 | <code>uq_merchant_material_version</code> | <code>certification_id</code>, <code>material_code</code>, <code>material_version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_material_cert</code> | <code>certification_id</code> | <code>merchant_certification</code> (<code>certification_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_material_confirmer</code> | <code>manually_confirmed_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_material_submitter</code> | <code>submitted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_material_applicability</code> | <code>(`applicability_code` in (_ascii\'REQUIRED\',_ascii\'CONDITIONAL_REQUIRED\',_ascii\'NOT_APPLICABLE\'))</code> | YES |
| <code>ck_merchant_material_code</code> | <code>(`material_code` in (_ascii\'MAT-FS-001\',_ascii\'MAT-FS-002\',_ascii\'MAT-FS-003\',_ascii\'MAT-FS-004\',_ascii\'MAT-FQ-001\',_ascii\'MAT-FQ-002\',_ascii\'MAT-FQ-003\',_ascii\'MAT-FQ-004\',_ascii\'MAT-VS-001\',_ascii\'MAT-VS-002\',_ascii\'MAT-VS-003\',_ascii\'MAT-VQ-001\',_ascii\'MAT-VQ-002\',_ascii\'MAT-VQ-003\'))</code> | YES |
| <code>ck_merchant_material_ref_format</code> | <code>regexp_like(`material_ref`,_ascii\'^mat_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_merchant_material_status</code> | <code>(`material_status_code` in (_ascii\'SUBMITTED\',_ascii\'CORRECTION_REQUIRED\',_ascii\'ACCEPTED\',_ascii\'REJECTED\'))</code> | YES |
| <code>ck_merchant_material_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_merchant_material_version</code> | <code>((`material_version` &gt; 0) and (`version` &gt;= 0))</code> | YES |

### merchant_certification_material_file_link

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_certification_material_file_link</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 5 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>merchant_material_file_link_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>merchant_material_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>file_metadata_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_merchant_file_link_file</code> | <code>file_metadata_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>merchant_material_file_link_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_material_file_link</code> | <code>merchant_material_id</code>, <code>file_metadata_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_file_link_material</code> | <code>merchant_material_id</code> | <code>merchant_certification_material</code> (<code>merchant_material_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_file_link_metadata</code> | <code>file_metadata_id</code> | <code>file_metadata</code> (<code>file_metadata_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_file_link_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### merchant_certification_review

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_certification_review</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>certification_review_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>review_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>certification_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>conclusion_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>correction_scope</code> | <code>varchar(1000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>rectification_due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>reviewer_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>certification_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_merchant_review_reviewer</code> | <code>reviewer_account_id</code> | BTREE |
| 普通索引 | <code>ix_merchant_review_cert</code> | <code>certification_id</code>, <code>created_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>certification_review_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_review_ref</code> | <code>review_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_review_cert</code> | <code>certification_id</code> | <code>merchant_certification</code> (<code>certification_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_review_reviewer</code> | <code>reviewer_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_review_conclusion</code> | <code>(`conclusion_code` in (_ascii\'CORRECTION_REQUIRED\',_ascii\'APPROVED\',_ascii\'REJECTED\'))</code> | YES |
| <code>ck_merchant_review_due</code> | <code>(((`conclusion_code` = _ascii\'CORRECTION_REQUIRED\') and (`rectification_due_at` is not null)) or ((`conclusion_code` &lt;&gt; _ascii\'CORRECTION_REQUIRED\') and (`rectification_due_at` is null)))</code> | YES |
| <code>ck_merchant_review_ref_format</code> | <code>regexp_like(`review_ref`,_ascii\'^review_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_merchant_review_version</code> | <code>((`certification_version` &gt; 0) and (`version` &gt;= 0))</code> | YES |

### merchant_certification_state_transition

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_certification_state_transition</code> |
| 表注释 | 商户统一认证状态变迁记录 |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 9 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>transition_id</code> | <code>bigint</code> | NO | NULL | 变迁主键（同时充当准入重检单调游标） | auto_increment | <code></code> |  |
| <code>certification_id</code> | <code>bigint</code> | NO | NULL | 关联商户认证主键 |  | <code></code> |  |
| <code>state_dimension_code</code> | <code>varchar(32)</code> | NO | NULL | EFFECTIVENESS / PROCESSING_PROGRESS |  | <code></code> | ascii / ascii_bin |
| <code>from_state_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>to_state_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>actor_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>request_id</code> | <code>varchar(128)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_merchant_cert_transition_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>ix_merchant_cert_transition</code> | <code>certification_id</code>, <code>transition_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>transition_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_cert_transition_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_cert_transition_cert</code> | <code>certification_id</code> | <code>merchant_certification</code> (<code>certification_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_cert_transition_change</code> | <code>((`from_state_code` is null) or (`from_state_code` &lt;&gt; `to_state_code`))</code> | YES |
| <code>ck_merchant_cert_transition_dimension</code> | <code>(`state_dimension_code` in (_utf8mb4\'EFFECTIVENESS\',_utf8mb4\'PROCESSING_PROGRESS\'))</code> | YES |

### merchant_material_structured_field

| 表属性 | 值 |
|---|---|
| 表名 | <code>merchant_material_structured_field</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 9 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>structured_field_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>merchant_material_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>field_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>field_value_summary</code> | <code>varchar(1000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>manually_confirmed</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>corrected_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>corrected_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_merchant_structured_corrector</code> | <code>corrected_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>structured_field_id</code> | BTREE |
| 唯一键 | <code>uq_merchant_structured_field</code> | <code>merchant_material_id</code>, <code>field_code</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_merchant_structured_corrector</code> | <code>corrected_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_merchant_structured_material</code> | <code>merchant_material_id</code> | <code>merchant_certification_material</code> (<code>merchant_material_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_merchant_structured_confirmed</code> | <code>(((`manually_confirmed` = 0) and (`corrected_by_account_id` is null) and (`corrected_at` is null)) or ((`manually_confirmed` = 1) and (`corrected_by_account_id` is not null) and (`corrected_at` is not null)))</code> | YES |
| <code>ck_merchant_structured_field_code</code> | <code>regexp_like(`field_code`,_ascii\'^(FS&#124;VS&#124;FQ&#124;VQ)_[A-Z0-9_]+$\')</code> | YES |
| <code>ck_merchant_structured_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |

### notification

| 表属性 | 值 |
|---|---|
| 表名 | <code>notification</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 29 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>notification_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>notification_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>recipient_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>source_event_key</code> | <code>varchar(128)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>notification_type_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>title</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>available_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>read_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>delivery_state_code</code> | <code>varchar(32)</code> | NO | <code>"AVAILABLE"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>created_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>reach_state_code</code> | <code>varchar(32)</code> | NO | <code>"DELIVERED"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>sent_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>delivered_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>confirmed_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>confirm_note</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>action_path</code> | <code>varchar(255)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>owner_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>followup_status_code</code> | <code>varchar(32)</code> | NO | <code>"NONE"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>followup_channel_code</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>followup_note</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>followup_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>followup_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_notification_created_by</code> | <code>created_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_notification_followup_by</code> | <code>followup_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_notification_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>ix_notification_followup</code> | <code>followup_status_code</code>, <code>organizer_id</code>, <code>market_id</code>, <code>created_at</code> | BTREE |
| 普通索引 | <code>ix_notification_owner</code> | <code>owner_account_id</code>, <code>followup_status_code</code> | BTREE |
| 普通索引 | <code>ix_notification_recipient_read</code> | <code>recipient_account_id</code>, <code>read_at</code>, <code>available_at</code> | BTREE |
| 普通索引 | <code>ix_notification_scope</code> | <code>organizer_id</code>, <code>market_id</code>, <code>available_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>notification_id</code> | BTREE |
| 唯一键 | <code>uq_notification_event</code> | <code>recipient_account_id</code>, <code>notification_type_code</code>, <code>source_event_key</code> | BTREE |
| 唯一键 | <code>uq_notification_ref</code> | <code>notification_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_notification_created_by</code> | <code>created_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_notification_followup_by</code> | <code>followup_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_notification_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_notification_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_notification_owner</code> | <code>owner_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_notification_recipient</code> | <code>recipient_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_notification_delivery_state</code> | <code>(`delivery_state_code` in (_ascii\'AVAILABLE\',_ascii\'DELIVERY_FAILED\'))</code> | YES |
| <code>ck_notification_followup_channel</code> | <code>((`followup_channel_code` is null) or (`followup_channel_code` in (_ascii\'MANUAL_CONTACT\',_ascii\'TASK_CARD_FORWARDED\',_ascii\'EMAIL_RETRIED\')))</code> | YES |
| <code>ck_notification_followup_state</code> | <code>(`followup_status_code` in (_ascii\'NONE\',_ascii\'PENDING\',_ascii\'RESOLVED\'))</code> | YES |
| <code>ck_notification_reach_state</code> | <code>(`reach_state_code` in (_ascii\'SENT\',_ascii\'DELIVERED\',_ascii\'READ\',_ascii\'CONFIRMED\',_ascii\'FAILED\'))</code> | YES |
| <code>ck_notification_read_time</code> | <code>((`read_at` is null) or (`read_at` &gt;= `available_at`))</code> | YES |
| <code>ck_notification_ref_format</code> | <code>regexp_like(`notification_ref`,_ascii\'^notif_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_notification_scope_pair</code> | <code>((`market_id` is null) or (`organizer_id` is not null))</code> | YES |
| <code>ck_notification_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_notification_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### notification_channel_delivery

| 表属性 | 值 |
|---|---|
| 表名 | <code>notification_channel_delivery</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>channel_delivery_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>delivery_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>notification_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>channel_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>recipient_address</code> | <code>varchar(255)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>status_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>attempt_count</code> | <code>int</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>provider_response</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>failure_code</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>failure_reason</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>sent_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>delivered_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_notif_channel_status</code> | <code>channel_code</code>, <code>status_code</code>, <code>updated_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>channel_delivery_id</code> | BTREE |
| 唯一键 | <code>uq_notif_channel</code> | <code>notification_id</code>, <code>channel_code</code> | BTREE |
| 唯一键 | <code>uq_notif_channel_ref</code> | <code>delivery_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_notif_channel_notification</code> | <code>notification_id</code> | <code>notification</code> (<code>notification_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_notif_channel_attempt</code> | <code>(`attempt_count` &gt;= 1)</code> | YES |
| <code>ck_notif_channel_code</code> | <code>(`channel_code` in (_utf8mb4\'IN_APP\',_utf8mb4\'EMAIL\'))</code> | YES |
| <code>ck_notif_channel_ref_format</code> | <code>regexp_like(`delivery_ref`,_utf8mb4\'^ndlv_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_notif_channel_status</code> | <code>(`status_code` in (_utf8mb4\'SENT\',_utf8mb4\'DELIVERED\',_utf8mb4\'FAILED\'))</code> | YES |

### onsite_allocation

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_allocation</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 10 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>allocation_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>allocation_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>merchant_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>booth_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>decision_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>current_marker</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |
| <code>current_slot</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when `current_marker` then 1 else NULL end)</code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>allocation_ref</code> | <code>allocation_ref</code> | BTREE |
| 普通索引 | <code>fk_onsite_allocation_booth</code> | <code>booth_id</code>, <code>market_id</code> | BTREE |
| 普通索引 | <code>fk_onsite_allocation_decision</code> | <code>decision_ref</code> | BTREE |
| 普通索引 | <code>fk_onsite_allocation_merchant</code> | <code>merchant_id</code> | BTREE |
| 普通索引 | <code>fk_onsite_allocation_participation</code> | <code>onsite_id</code>, <code>market_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>allocation_id</code> | BTREE |
| 唯一键 | <code>uq_onsite_market_merchant</code> | <code>market_id</code>, <code>merchant_id</code>, <code>current_slot</code> | BTREE |
| 唯一键 | <code>uq_onsite_one_booth</code> | <code>onsite_id</code>, <code>current_slot</code> | BTREE |
| 唯一键 | <code>uq_onsite_one_merchant</code> | <code>booth_id</code>, <code>current_slot</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_allocation_booth</code> | <code>booth_id</code>, <code>market_id</code> | <code>onsite_booth</code> (<code>booth_id</code>, <code>market_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_allocation_decision</code> | <code>decision_ref</code> | <code>participation_decision</code> (<code>decision_ref</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_allocation_merchant</code> | <code>merchant_id</code> | <code>merchant</code> (<code>merchant_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_allocation_participation</code> | <code>onsite_id</code>, <code>market_id</code> | <code>onsite_participation</code> (<code>onsite_id</code>, <code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### onsite_booth

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_booth</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 7 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>booth_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>booth_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>label</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>booth_ref</code> | <code>booth_ref</code> | BTREE |
| 普通索引 | <code>fk_onsite_booth_actor</code> | <code>created_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>booth_id</code> | BTREE |
| 唯一键 | <code>uq_onsite_booth_code</code> | <code>market_id</code>, <code>code</code> | BTREE |
| 唯一键 | <code>uq_onsite_booth_scope</code> | <code>booth_id</code>, <code>market_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_booth_actor</code> | <code>created_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_booth_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### onsite_deadline_policy

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_deadline_policy</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 5 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>policy_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>deadline_limit_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_onsite_policy_actor</code> | <code>updated_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>policy_id</code> | BTREE |
| 唯一键 | <code>uq_onsite_deadline_policy_market</code> | <code>market_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_policy_actor</code> | <code>updated_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_policy_market</code> | <code>market_id</code> | <code>food_market</code> (<code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_onsite_policy_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### onsite_evidence_link

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_evidence_link</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 2 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>fact_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>file_metadata_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>file_metadata_id</code> | <code>file_metadata_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>fact_id</code>, <code>file_metadata_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_evidence_fact</code> | <code>fact_id</code> | <code>onsite_fact</code> (<code>fact_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_evidence_file</code> | <code>file_metadata_id</code> | <code>file_metadata</code> (<code>file_metadata_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### onsite_fact

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_fact</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 9 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>fact_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>fact_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>rectification_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>type_code</code> | <code>varchar(48)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>data_json</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>recorded_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>fact_ref</code> | <code>fact_ref</code> | BTREE |
| 普通索引 | <code>fk_onsite_fact_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>fk_onsite_fact_rectification</code> | <code>rectification_id</code>, <code>onsite_id</code> | BTREE |
| 普通索引 | <code>ix_onsite_fact_history</code> | <code>onsite_id</code>, <code>fact_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>fact_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_fact_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_fact_participation</code> | <code>onsite_id</code> | <code>onsite_participation</code> (<code>onsite_id</code>) | NO ACTION | NO ACTION |
| <code>fk_onsite_fact_rectification</code> | <code>rectification_id</code>, <code>onsite_id</code> | <code>onsite_rectification</code> (<code>rectification_id</code>, <code>onsite_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### onsite_inspection

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_inspection</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 7 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>inspection_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>inspection_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>outcome_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>facts_summary</code> | <code>varchar(2000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>fact_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_onsite_inspection_participation</code> | <code>onsite_id</code> | BTREE |
| 唯一键 | <code>inspection_ref</code> | <code>inspection_ref</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>inspection_id</code> | BTREE |
| 唯一键 | <code>uq_onsite_inspection_scope</code> | <code>inspection_id</code>, <code>onsite_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_inspection_participation</code> | <code>onsite_id</code> | <code>onsite_participation</code> (<code>onsite_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_onsite_inspection_outcome</code> | <code>(`outcome_code` in (_utf8mb4\'NORMAL\',_utf8mb4\'ABNORMAL\'))</code> | YES |

### onsite_participation

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_participation</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 13 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>onsite_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>allocation_status</code> | <code>varchar(32)</code> | NO | <code>"UNASSIGNED"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>attendance_status</code> | <code>varchar(32)</code> | NO | <code>"NOT_CHECKED"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>operating_disposition</code> | <code>varchar(32)</code> | NO | <code>"UNDETERMINED"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>attended</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>qualification_blocked</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>basis_reason</code> | <code>varchar(64)</code> | NO | <code>"CLEAR"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>application_id</code> | <code>application_id</code> | BTREE |
| 普通索引 | <code>fk_onsite_application</code> | <code>application_id</code>, <code>organizer_id</code>, <code>market_id</code> | BTREE |
| 普通索引 | <code>ix_onsite_participation_market_attendance</code> | <code>market_id</code>, <code>attendance_status</code> | BTREE |
| 唯一键 | <code>onsite_ref</code> | <code>onsite_ref</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>onsite_id</code> | BTREE |
| 唯一键 | <code>uq_onsite_participation_scope</code> | <code>onsite_id</code>, <code>market_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_application</code> | <code>application_id</code>, <code>organizer_id</code>, <code>market_id</code> | <code>activity_application</code> (<code>application_id</code>, <code>organizer_id</code>, <code>market_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_onsite_allocation</code> | <code>(`allocation_status` in (_utf8mb4\'UNASSIGNED\',_utf8mb4\'ASSIGNED\',_utf8mb4\'NEEDS_ADJUSTMENT\',_utf8mb4\'PAUSED_QUALIFICATION\',_utf8mb4\'RELEASED\'))</code> | YES |
| <code>ck_onsite_attendance</code> | <code>(`attendance_status` in (_utf8mb4\'NOT_CHECKED\',_utf8mb4\'CHECKED_IN\',_utf8mb4\'MANUAL_PENDING\',_utf8mb4\'MANUAL_CONFIRMED\',_utf8mb4\'OFFLINE_PENDING\',_utf8mb4\'LATE_PENDING\',_utf8mb4\'EXCEPTION\',_utf8mb4\'NO_SHOW\',_utf8mb4\'PAUSED_QUALIFICATION\'))</code> | YES |
| <code>ck_onsite_disposition</code> | <code>(`operating_disposition` in (_utf8mb4\'UNDETERMINED\',_utf8mb4\'CONTINUE\',_utf8mb4\'PAUSE\',_utf8mb4\'CANNOT_CONTINUE\'))</code> | YES |
| <code>ck_onsite_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### onsite_rectification

| 表属性 | 值 |
|---|---|
| 表名 | <code>onsite_rectification</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 12 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>rectification_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>rectification_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>inspection_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>state_code</code> | <code>varchar(32)</code> | NO | <code>"WAITING_MERCHANT"</code> |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>requirement_summary</code> | <code>varchar(2000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>evidence_required</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |
| <code>due_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>latest_submission_ref</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>latest_review_ref</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>evidence_complete</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_onsite_rectification_inspection</code> | <code>inspection_id</code>, <code>onsite_id</code> | BTREE |
| 唯一键 | <code>inspection_id</code> | <code>inspection_id</code> | BTREE |
| 普通索引 | <code>ix_onsite_rectification_onsite_state</code> | <code>onsite_id</code>, <code>state_code</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>rectification_id</code> | BTREE |
| 唯一键 | <code>rectification_ref</code> | <code>rectification_ref</code> | BTREE |
| 唯一键 | <code>uq_onsite_rectification_scope</code> | <code>rectification_id</code>, <code>onsite_id</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_onsite_rectification_inspection</code> | <code>inspection_id</code>, <code>onsite_id</code> | <code>onsite_inspection</code> (<code>inspection_id</code>, <code>onsite_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_onsite_rectification_state</code> | <code>(`state_code` in (_utf8mb4\'WAITING_MERCHANT\',_utf8mb4\'WAITING_RECHECK\',_utf8mb4\'CONTINUE_RECTIFICATION\',_utf8mb4\'CLOSED\'))</code> | YES |
| <code>ck_onsite_rectification_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### organizer

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 16 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>organizer_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>display_name</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>cert_effect_status</code> | <code>varchar(32)</code> | NO | <code>"NOT_SUBMITTED"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>current_certification_ref</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>cert_valid_from</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>cert_valid_until</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>cert_process_kind</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>cert_process_status</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>cert_version</code> | <code>bigint unsigned</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>cert_updated_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>current_case_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_organizer_current_case</code> | <code>current_case_id</code> | BTREE |
| 普通索引 | <code>ix_organizer_cert_status</code> | <code>cert_effect_status</code>, <code>cert_process_kind</code>, <code>cert_process_status</code> | BTREE |
| 普通索引 | <code>ix_organizer_created_by</code> | <code>created_by_account_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>organizer_id</code> | BTREE |
| 唯一键 | <code>uq_organizer_ref</code> | <code>organizer_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_organizer_created_by</code> | <code>created_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_organizer_current_case</code> | <code>current_case_id</code> | <code>organizer_certification_case</code> (<code>case_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_organizer_cert_effect_status</code> | <code>(`cert_effect_status` in (_ascii\'NOT_SUBMITTED\',_ascii\'APPROVED_VALID\',_ascii\'REJECTED\',_ascii\'INVALIDATED\'))</code> | YES |
| <code>chk_organizer_cert_process_kind</code> | <code>((`cert_process_kind` is null) or (`cert_process_kind` in (_ascii\'FIRST\',_ascii\'CORRECTION\',_ascii\'NORMAL_UPDATE\',_ascii\'REAUTHENTICATION\')))</code> | YES |
| <code>chk_organizer_cert_process_pair</code> | <code>(((`cert_process_kind` is null) and (`cert_process_status` is null)) or ((`cert_process_kind` is not null) and (`cert_process_status` is not null)))</code> | YES |
| <code>chk_organizer_cert_process_status</code> | <code>((`cert_process_status` is null) or (`cert_process_status` in (_ascii\'IN_REVIEW\',_ascii\'CORRECTION_REQUIRED\',_ascii\'CLOSED\')))</code> | YES |
| <code>chk_organizer_cert_version</code> | <code>(`cert_version` &gt;= 0)</code> | YES |
| <code>ck_organizer_ref_format</code> | <code>regexp_like(`organizer_ref`,_ascii\'^org_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_organizer_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_organizer_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### organizer_certification_case

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer_certification_case</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 15 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>case_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>case_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>case_kind</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>case_status</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>is_current_process</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>current_process_marker</code> | <code>tinyint(1)</code> | YES | NULL |  | STORED GENERATED | <code>(case when (`is_current_process` = 1) then 1 else NULL end)</code> |  |
| <code>submitted_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>decision_code</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>decision_reason</code> | <code>varchar(2000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>decided_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint unsigned</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>submitted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>decided_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>source_case_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_org_cert_case_decider</code> | <code>decided_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_org_cert_case_source</code> | <code>source_case_id</code> | BTREE |
| 普通索引 | <code>fk_org_cert_case_submitter</code> | <code>submitted_by_account_id</code> | BTREE |
| 普通索引 | <code>idx_org_cert_case_org_time</code> | <code>organizer_id</code>, <code>submitted_at</code> DESC | BTREE |
| 主键 | <code>PRIMARY</code> | <code>case_id</code> | BTREE |
| 唯一键 | <code>uq_org_cert_case_ref</code> | <code>case_ref</code> | BTREE |
| 唯一键 | <code>uq_org_cert_current_case</code> | <code>organizer_id</code>, <code>current_process_marker</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_org_cert_case_decider</code> | <code>decided_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_case_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_case_source</code> | <code>source_case_id</code> | <code>organizer_certification_case</code> (<code>case_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_case_submitter</code> | <code>submitted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_org_cert_case_kind</code> | <code>(`case_kind` in (_ascii\'FIRST\',_ascii\'CORRECTION\',_ascii\'NORMAL_UPDATE\',_ascii\'REAUTHENTICATION\'))</code> | YES |
| <code>chk_org_cert_case_status</code> | <code>(`case_status` in (_ascii\'SUBMITTED\',_ascii\'UNDER_REVIEW\',_ascii\'CORRECTION_REQUIRED\',_ascii\'APPROVED\',_ascii\'REJECTED\',_ascii\'CLOSED\'))</code> | YES |
| <code>chk_org_cert_case_version</code> | <code>(`version` &gt;= 0)</code> | YES |
| <code>chk_org_cert_decision</code> | <code>((`decision_code` is null) or (`decision_code` in (_ascii\'CORRECTION_REQUIRED\',_ascii\'APPROVED\',_ascii\'REJECTED\')))</code> | YES |

### organizer_certification_history

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer_certification_history</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 12 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>history_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>history_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>from_effect_status</code> | <code>varchar(32)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>to_effect_status</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>reason_text</code> | <code>varchar(2000)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>occurred_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint unsigned</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>case_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>audit_log_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_org_cert_history_actor</code> | <code>actor_account_id</code> | BTREE |
| 普通索引 | <code>fk_org_cert_history_audit</code> | <code>audit_log_id</code> | BTREE |
| 普通索引 | <code>fk_org_cert_history_case</code> | <code>case_id</code> | BTREE |
| 普通索引 | <code>idx_org_cert_history_org_time</code> | <code>organizer_id</code>, <code>occurred_at</code> DESC | BTREE |
| 主键 | <code>PRIMARY</code> | <code>history_id</code> | BTREE |
| 唯一键 | <code>uq_org_cert_history_ref</code> | <code>history_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_org_cert_history_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_history_audit</code> | <code>audit_log_id</code> | <code>audit_log</code> (<code>audit_log_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_history_case</code> | <code>case_id</code> | <code>organizer_certification_case</code> (<code>case_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_history_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_org_cert_history_to_status</code> | <code>(`to_effect_status` in (_ascii\'NOT_SUBMITTED\',_ascii\'APPROVED_VALID\',_ascii\'REJECTED\',_ascii\'INVALIDATED\'))</code> | YES |

### organizer_certification_material

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer_certification_material</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>material_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>material_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>material_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>material_version</code> | <code>bigint unsigned</code> | NO | NULL |  |  | <code></code> |  |
| <code>file_metadata_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>structured_facts</code> | <code>json</code> | YES | NULL |  |  | <code></code> |  |
| <code>submission_status</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>visibility_class</code> | <code>varchar(40)</code> | NO | <code>"ORGANIZER_OWN"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>submitted_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>case_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>submitted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_org_cert_material_submitter</code> | <code>submitted_by_account_id</code> | BTREE |
| 普通索引 | <code>idx_org_cert_material_case</code> | <code>case_id</code>, <code>material_code</code> | BTREE |
| 普通索引 | <code>idx_org_cert_material_file</code> | <code>file_metadata_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>material_id</code> | BTREE |
| 唯一键 | <code>uq_org_cert_material_ref</code> | <code>material_ref</code> | BTREE |
| 唯一键 | <code>uq_org_cert_material_version</code> | <code>case_id</code>, <code>material_code</code>, <code>material_version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_org_cert_material_case</code> | <code>case_id</code> | <code>organizer_certification_case</code> (<code>case_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_material_file_metadata</code> | <code>file_metadata_id</code> | <code>file_metadata</code> (<code>file_metadata_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_cert_material_submitter</code> | <code>submitted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>chk_org_cert_material_code</code> | <code>(`material_code` in (_ascii\'MAT-ORG-001\',_ascii\'MAT-ORG-002\',_ascii\'MAT-ORG-003\'))</code> | YES |
| <code>chk_org_cert_material_json</code> | <code>((`structured_facts` is null) or json_valid(`structured_facts`))</code> | YES |
| <code>chk_org_cert_material_status</code> | <code>(`submission_status` in (_ascii\'SUBMITTED\',_ascii\'CORRECTION_REQUIRED\',_ascii\'ACCEPTED\',_ascii\'REJECTED\'))</code> | YES |
| <code>chk_org_cert_material_version</code> | <code>(`material_version` &gt; 0)</code> | YES |
| <code>chk_org_cert_material_visibility</code> | <code>(`visibility_class` in (_ascii\'PLATFORM_GOVERNANCE\',_ascii\'ORGANIZER_OWN\'))</code> | YES |

### organizer_member

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer_member</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 15 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>organizer_member_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>member_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>effective_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>expires_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>revoked_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>is_current</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |
| <code>current_unique_marker</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when (`is_current` = true) then 1 else NULL end)</code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>granted_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>revoked_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>revocation_reason</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_member_granted_by</code> | <code>granted_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_member_revoked_by</code> | <code>revoked_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_member_account</code> | <code>account_id</code>, <code>is_current</code>, <code>effective_at</code> | BTREE |
| 普通索引 | <code>ix_member_organizer_account</code> | <code>organizer_id</code>, <code>account_id</code>, <code>is_current</code>, <code>effective_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>organizer_member_id</code> | BTREE |
| 唯一键 | <code>uq_member_current</code> | <code>organizer_id</code>, <code>account_id</code>, <code>current_unique_marker</code> | BTREE |
| 唯一键 | <code>uq_member_identity</code> | <code>organizer_member_id</code>, <code>organizer_id</code> | BTREE |
| 唯一键 | <code>uq_member_ref</code> | <code>member_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_member_account</code> | <code>account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_member_granted_by</code> | <code>granted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_member_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_member_revoked_by</code> | <code>revoked_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_member_current_state</code> | <code>((`is_current` = false) or (`revoked_at` is null))</code> | YES |
| <code>ck_member_ref_format</code> | <code>regexp_like(`member_ref`,_utf8mb4\'^mem_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_member_revoke_order</code> | <code>((`revoked_at` is null) or (`revoked_at` &gt;= `effective_at`))</code> | YES |
| <code>ck_member_time_order</code> | <code>((`expires_at` is null) or (`expires_at` &gt; `effective_at`))</code> | YES |
| <code>ck_member_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### organizer_member_invitation

| 表属性 | 值 |
|---|---|
| 表名 | <code>organizer_member_invitation</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 15 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>invitation_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>invitation_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>organizer_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>invited_by_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>target_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>target_login_identifier</code> | <code>varchar(255)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>invite_code_hash</code> | <code>char(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>invitation_status_code</code> | <code>varchar(32)</code> | NO | <code>"PENDING"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>expires_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>accepted_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>accepted_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>resulting_member_ref</code> | <code>varchar(64)</code> | YES | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_org_inv_accepted_by</code> | <code>accepted_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_org_inv_invited_by</code> | <code>invited_by_account_id</code> | BTREE |
| 普通索引 | <code>ix_org_invitation_organizer</code> | <code>organizer_id</code>, <code>created_at</code> | BTREE |
| 普通索引 | <code>ix_org_invitation_target</code> | <code>target_account_id</code>, <code>invitation_status_code</code>, <code>expires_at</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>invitation_id</code> | BTREE |
| 唯一键 | <code>uq_org_invitation_code_hash</code> | <code>invite_code_hash</code> | BTREE |
| 唯一键 | <code>uq_org_invitation_ref</code> | <code>invitation_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_org_inv_accepted_by</code> | <code>accepted_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_inv_invited_by</code> | <code>invited_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_inv_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_org_inv_target</code> | <code>target_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_org_inv_accept_state</code> | <code>(((`invitation_status_code` = _latin1\'ACCEPTED\') and (`accepted_at` is not null) and (`accepted_by_account_id` is not null)) or ((`invitation_status_code` &lt;&gt; _latin1\'ACCEPTED\') and (`accepted_at` is null) and (`accepted_by_account_id` is null)))</code> | YES |
| <code>ck_org_inv_ref_format</code> | <code>regexp_like(`invitation_ref`,_latin1\'^inv_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_org_inv_status</code> | <code>(`invitation_status_code` in (_latin1\'PENDING\',_latin1\'ACCEPTED\',_latin1\'EXPIRED\'))</code> | YES |
| <code>ck_org_inv_time_order</code> | <code>(`expires_at` &gt; `created_at`)</code> | YES |
| <code>ck_org_inv_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### participation_decision

| 表属性 | 值 |
|---|---|
| 表名 | <code>participation_decision</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 15 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>material_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>participation_decision_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>decision_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>review_round</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>conclusion_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>effect_status_code</code> | <code>varchar(48)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>reason_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>previous_decision_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>certification_check_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>current_marker</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |
| <code>current_slot</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when `current_marker` then 1 else NULL end)</code> |  |
| <code>reviewer_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>assignment_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 唯一键 | <code>decision_ref</code> | <code>decision_ref</code> | BTREE |
| 普通索引 | <code>fk_decision_actor</code> | <code>reviewer_account_id</code> | BTREE |
| 普通索引 | <code>fk_decision_assignment</code> | <code>assignment_ref</code> | BTREE |
| 普通索引 | <code>fk_decision_check</code> | <code>application_id</code>, <code>certification_check_id</code> | BTREE |
| 普通索引 | <code>fk_decision_previous</code> | <code>application_id</code>, <code>previous_decision_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>participation_decision_id</code> | BTREE |
| 唯一键 | <code>uq_decision_application</code> | <code>application_id</code>, <code>participation_decision_id</code> | BTREE |
| 唯一键 | <code>uq_decision_current</code> | <code>application_id</code>, <code>current_slot</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_decision_actor</code> | <code>reviewer_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_decision_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |
| <code>fk_decision_assignment</code> | <code>assignment_ref</code> | <code>activity_reviewer_assignment</code> (<code>assignment_ref</code>) | NO ACTION | NO ACTION |
| <code>fk_decision_check</code> | <code>application_id</code>, <code>certification_check_id</code> | <code>application_certification_check</code> (<code>application_id</code>, <code>certification_check_id</code>) | NO ACTION | NO ACTION |
| <code>fk_decision_previous</code> | <code>application_id</code>, <code>previous_decision_id</code> | <code>participation_decision</code> (<code>application_id</code>, <code>participation_decision_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_decision_conclusion</code> | <code>(`conclusion_code` in (_utf8mb4\'ALLOW\',_utf8mb4\'DENY\'))</code> | YES |
| <code>ck_decision_effect</code> | <code>(`effect_status_code` in (_utf8mb4\'CURRENT\',_utf8mb4\'WAITING_CERTIFICATION_REASSESSMENT\',_utf8mb4\'WAITING_BASIS_REVIEW\',_utf8mb4\'REVIEWING\'))</code> | YES |

### participation_publication

| 表属性 | 值 |
|---|---|
| 表名 | <code>participation_publication</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>publication_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>publication_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>onsite_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>period_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>state_code</code> | <code>varchar(16)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>merchant_display_name</code> | <code>varchar(200)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>booth_display_name</code> | <code>varchar(200)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>basis_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>merchant_confirmed</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>consent_source_code</code> | <code>varchar(32)</code> | NO | <code>"MANUAL_CONFIRMATION"</code> |  |  | <code></code> | ascii / ascii_bin |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_participation_publication_state_period</code> | <code>state_code</code>, <code>period_code</code> | BTREE |
| 唯一键 | <code>onsite_id</code> | <code>onsite_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>publication_id</code> | BTREE |
| 唯一键 | <code>uq_participation_publication_ref</code> | <code>publication_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_publication_onsite</code> | <code>onsite_id</code> | <code>onsite_participation</code> (<code>onsite_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_publication_consent_source</code> | <code>(`consent_source_code` in (_ascii\'MANUAL_CONFIRMATION\',_ascii\'APPLICATION_CONSENT\'))</code> | YES |
| <code>ck_publication_fields</code> | <code>((`merchant_display_name` is not null) or (`booth_display_name` is not null))</code> | YES |
| <code>ck_publication_period</code> | <code>(`period_code` in (_utf8mb4\'ACTIVE\',_utf8mb4\'POST_EVENT\'))</code> | YES |
| <code>ck_publication_state</code> | <code>(`state_code` in (_utf8mb4\'PENDING\',_utf8mb4\'PUBLISHED\',_utf8mb4\'WITHDRAWN\'))</code> | YES |
| <code>ck_publication_version</code> | <code>(`version` &gt; 0)</code> | YES |

### participation_publication_history

| 表属性 | 值 |
|---|---|
| 表名 | <code>participation_publication_history</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 8 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>history_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>history_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>action_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>snapshot_json</code> | <code>json</code> | NO | NULL |  |  | <code></code> |  |
| <code>actor_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>recorded_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>publication_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_publication_history_actor</code> | <code>actor_account_id</code> | BTREE |
| 唯一键 | <code>history_ref</code> | <code>history_ref</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>history_id</code> | BTREE |
| 唯一键 | <code>uq_publication_history_version</code> | <code>publication_id</code>, <code>version</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_publication_history</code> | <code>publication_id</code> | <code>participation_publication</code> (<code>publication_id</code>) | NO ACTION | NO ACTION |
| <code>fk_publication_history_actor</code> | <code>actor_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

无 CHECK 约束。

### todo_item

| 表属性 | 值 |
|---|---|
| 表名 | <code>todo_item</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 17 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>todo_item_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>todo_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>assignee_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>organizer_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>market_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>source_event_key</code> | <code>varchar(128)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>todo_type_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>todo_state_code</code> | <code>varchar(32)</code> | NO | <code>"PENDING"</code> |  |  | <code></code> | ascii / ascii_bin |
| <code>title</code> | <code>varchar(200)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>summary</code> | <code>varchar(500)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>acknowledged_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>completed_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>completed_by_account_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>version</code> | <code>bigint</code> | NO | <code>"0"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_todo_completed_by</code> | <code>completed_by_account_id</code> | BTREE |
| 普通索引 | <code>fk_todo_market</code> | <code>market_id</code>, <code>organizer_id</code> | BTREE |
| 普通索引 | <code>ix_todo_assignee_state_due</code> | <code>assignee_account_id</code>, <code>todo_state_code</code>, <code>due_at</code> | BTREE |
| 普通索引 | <code>ix_todo_scope_state</code> | <code>organizer_id</code>, <code>market_id</code>, <code>todo_state_code</code> | BTREE |
| 普通索引 | <code>ix_todo_source_event_state</code> | <code>source_event_key</code>, <code>todo_state_code</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>todo_item_id</code> | BTREE |
| 唯一键 | <code>uq_todo_event</code> | <code>assignee_account_id</code>, <code>todo_type_code</code>, <code>source_event_key</code> | BTREE |
| 唯一键 | <code>uq_todo_ref</code> | <code>todo_ref</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_todo_assignee</code> | <code>assignee_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_todo_completed_by</code> | <code>completed_by_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_todo_market</code> | <code>market_id</code>, <code>organizer_id</code> | <code>food_market</code> (<code>market_id</code>, <code>organizer_id</code>) | NO ACTION | NO ACTION |
| <code>fk_todo_organizer</code> | <code>organizer_id</code> | <code>organizer</code> (<code>organizer_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_todo_completion_state</code> | <code>(((`todo_state_code` = _ascii\'COMPLETED\') and (`completed_at` is not null)) or ((`todo_state_code` &lt;&gt; _ascii\'COMPLETED\') and (`completed_at` is null)))</code> | YES |
| <code>ck_todo_completion_time</code> | <code>((`completed_at` is null) or (`completed_at` &gt;= `created_at`))</code> | YES |
| <code>ck_todo_ref_format</code> | <code>regexp_like(`todo_ref`,_ascii\'^todo_[0-9a-f]{32}$\')</code> | YES |
| <code>ck_todo_scope_pair</code> | <code>((`market_id` is null) or (`organizer_id` is not null))</code> | YES |
| <code>ck_todo_state</code> | <code>(`todo_state_code` in (_ascii\'PENDING\',_ascii\'COMPLETED\',_ascii\'TRANSFERRED\'))</code> | YES |
| <code>ck_todo_time_order</code> | <code>(`created_at` &lt;= `updated_at`)</code> | YES |
| <code>ck_todo_version</code> | <code>(`version` &gt;= 0)</code> | YES |

### user_account

| 表属性 | 值 |
|---|---|
| 表名 | <code>user_account</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 11 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>account_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>login_identifier</code> | <code>varchar(255)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_bin |
| <code>password_hash</code> | <code>varchar(255)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>account_status_code</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>updated_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |
| <code>account_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>must_change_password</code> | <code>tinyint(1)</code> | NO | <code>"0"</code> |  |  | <code></code> |  |
| <code>password_updated_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>contact_email</code> | <code>varchar(255)</code> | YES | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>email_notification_enabled</code> | <code>tinyint(1)</code> | NO | <code>"1"</code> |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>ix_user_account_status_code</code> | <code>account_status_code</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>account_id</code> | BTREE |
| 唯一键 | <code>uq_user_account_account_ref</code> | <code>account_ref</code> | BTREE |
| 唯一键 | <code>uq_user_account_login_identifier</code> | <code>login_identifier</code> | BTREE |

#### 外键

无外键。

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_user_account_account_ref_format</code> | <code>regexp_like(`account_ref`,_ascii\'^acct_[0-9a-f]{32}$\')</code> | YES |

### vendor_special_confirmation

| 表属性 | 值 |
|---|---|
| 表名 | <code>vendor_special_confirmation</code> |
| 表注释 |  |
| 存储引擎 | InnoDB |
| 表排序规则 | utf8mb4_0900_ai_ci |
| 字段数 | 14 |

#### 字段

| 字段名 | 类型 | 可空 | 默认值 | 字段注释 | EXTRA | 生成表达式 | 字符集 / 排序规则 |
|---|---|---|---|---|---|---|---|
| <code>material_version</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>special_confirmation_id</code> | <code>bigint</code> | NO | NULL |  | auto_increment | <code></code> |  |
| <code>special_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>application_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>review_round</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>conclusion_code</code> | <code>varchar(32)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>basis_summary</code> | <code>varchar(1000)</code> | NO | NULL |  |  | <code></code> | utf8mb4 / utf8mb4_0900_ai_ci |
| <code>due_at</code> | <code>datetime(6)</code> | YES | NULL |  |  | <code></code> |  |
| <code>previous_confirmation_id</code> | <code>bigint</code> | YES | NULL |  |  | <code></code> |  |
| <code>current_marker</code> | <code>tinyint(1)</code> | NO | NULL |  |  | <code></code> |  |
| <code>current_slot</code> | <code>tinyint</code> | YES | NULL |  | STORED GENERATED | <code>(case when `current_marker` then 1 else NULL end)</code> |  |
| <code>reviewer_account_id</code> | <code>bigint</code> | NO | NULL |  |  | <code></code> |  |
| <code>assignment_ref</code> | <code>varchar(64)</code> | NO | NULL |  |  | <code></code> | ascii / ascii_bin |
| <code>created_at</code> | <code>datetime(6)</code> | NO | NULL |  |  | <code></code> |  |

#### 主键、唯一键与普通索引

| 类别 | 索引名 | 列（顺序） | 索引类型 |
|---|---|---|---|
| 普通索引 | <code>fk_special_actor</code> | <code>reviewer_account_id</code> | BTREE |
| 普通索引 | <code>fk_special_assignment</code> | <code>assignment_ref</code> | BTREE |
| 普通索引 | <code>fk_special_previous</code> | <code>application_id</code>, <code>previous_confirmation_id</code> | BTREE |
| 主键 | <code>PRIMARY</code> | <code>special_confirmation_id</code> | BTREE |
| 唯一键 | <code>special_ref</code> | <code>special_ref</code> | BTREE |
| 唯一键 | <code>uq_special_application</code> | <code>application_id</code>, <code>special_confirmation_id</code> | BTREE |
| 唯一键 | <code>uq_special_current</code> | <code>application_id</code>, <code>current_slot</code> | BTREE |

#### 外键

| 外键名 | 本表列 | 引用表与列 | ON UPDATE | ON DELETE |
|---|---|---|---|---|
| <code>fk_special_actor</code> | <code>reviewer_account_id</code> | <code>user_account</code> (<code>account_id</code>) | NO ACTION | NO ACTION |
| <code>fk_special_application</code> | <code>application_id</code> | <code>activity_application</code> (<code>application_id</code>) | NO ACTION | NO ACTION |
| <code>fk_special_assignment</code> | <code>assignment_ref</code> | <code>activity_reviewer_assignment</code> (<code>assignment_ref</code>) | NO ACTION | NO ACTION |
| <code>fk_special_previous</code> | <code>application_id</code>, <code>previous_confirmation_id</code> | <code>vendor_special_confirmation</code> (<code>application_id</code>, <code>special_confirmation_id</code>) | NO ACTION | NO ACTION |

#### CHECK 约束

| 约束名 | 表达式 | ENFORCED |
|---|---|---|
| <code>ck_special_conclusion</code> | <code>(`conclusion_code` in (_utf8mb4\'ALLOW_CONTINUE\',_utf8mb4\'DENY_CONTINUE\',_utf8mb4\'SUPPLEMENT_REQUIRED\'))</code> | YES |

## 3. 视图

当前数据库无视图。
