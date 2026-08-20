# Controller 与 HTTP API

## 保持 Controller 薄层

- Controller 只负责 Mapping、Header/Path/Query/Body 绑定、边界校验、必要的当前用户或上下文入口读取、权限/日志/限流等既有注解、Service 调用和契约允许的响应。
- 禁止 Controller 直接依赖 Mapper、直接多表查询或写入、承载大段业务规则、进入事务、复制业务响应对象、散落业务错误字符串或用 Map 替代明确 DTO/VO。
- 默认依赖注入采用 @Resource；不要仅因“现代化”偏好把项目统一改成构造器注入或把 @Autowired 批量重写。当前项目已有正式相反规范时服从项目规范。
- 普通业务 Controller 默认返回明确的 Result<T>，禁止 raw Result。特殊文件下载、streaming、SSE 或其他协议响应可以使用项目批准的特殊类型。

## 返回与错误

- Result<T> 的普通基础形态使用明确的 Integer code、String msg 和 T data，并提供 success()、success(T data)、success(T data, String msg) 等清晰工厂；具体字段以项目契约为准。
- 业务失败优先抛出受控业务异常，由统一异常处理器转换为稳定错误码和正确 HTTP status；不要让普通 Controller 到处 Result.error("...")。
- 不把所有错误压成 400 或把所有 HTTP 响应伪装成 200。错误响应不得泄露异常栈、SQL、路径、密钥、Token 或越权对象细节。详见 exception-security.md。
- ResponseEntity 不作为普通业务 Controller 的主要表达方式；只有项目契约要求的特殊响应使用它。
- 不要为普通业务响应堆叠大量 XxxEnvelope 包装类；只有协议边界确有不同语义时才建立独立响应类型。

## 请求校验

- 结构化输入优先在 DTO 上使用 @Valid、@Validated、@NotNull、@NotBlank、@Size、@Min、@Max、@Pattern 等 Jakarta Validation。
- Bean Validation 只负责请求边界可判断的结构规则；跨字段、跨对象、权限、数据范围和状态前置条件放在 Service/Application。
- 不从客户端接受并信任角色、租户、对象归属或责任信息；服务端重新确认这些事实。

一个薄 Controller 可以保持如下形态，真实类名和契约以项目为准：

    @PostMapping("/extractSummary")
    public Result<String> extractSummary(
            @Valid @RequestBody ItemSummaryDTO request) {
        String summary = itemService.extractSummary(request.getContent());
        return Result.success(summary);
    }
