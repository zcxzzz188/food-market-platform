package com.zcx.domain.entity.notice;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 责任待办正式事实；关键待办在业务事务内写入。 */
@Data
public class TodoItem {

    /** 数据库内部待办主键。 */
    @TableId("todo_item_id")
    private Long id;

    /** 对外待办引用。 */
    private String todoRef;

    /** 当前责任账户内部主键。 */
    private Long assigneeAccountId;

    /** 组织范围；平台待办为空。 */
    private Long organizerId;

    /** 活动范围；非活动待办为空。 */
    private Long marketId;

    /** 来源事件幂等键。 */
    private String sourceEventKey;

    /** 待办类型代码。 */
    private String todoTypeCode;

    /** 待办状态。 */
    private String todoStateCode;

    /** 最小标题。 */
    private String title;

    /** 最小摘要。 */
    private String summary;

    /** 可选期限。 */
    private LocalDateTime dueAt;

    /** 本人确认时间。 */
    private LocalDateTime acknowledgedAt;

    /** 完成时间；不等同于确认时间。 */
    private LocalDateTime completedAt;

    /** 完成人账户内部主键。 */
    private Long completedByAccountId;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 处理并发版本。 */
    private Long version;
}
