package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 指定活动当前审核责任人及其变更历史。 */
@Data
public class ActivityReviewerAssignment {

    /** 数据库内部责任指定主键。 */
    @TableId("assignment_id")
    private Long id;

    /** 对外责任指定引用。 */
    private String assignmentRef;

    /** 所属组织内部主键。 */
    private Long organizerId;

    /** 活动内部主键。 */
    private Long marketId;

    /** 被指定成员内部主键。 */
    private Long organizerMemberId;

    /** 责任生效时间。 */
    private LocalDateTime assignedAt;

    /** 责任结束时间；当前记录为空。 */
    private LocalDateTime endedAt;

    /** 是否为当前责任。 */
    @TableField("is_current")
    private boolean current;

    /** 乐观锁版本。 */
    private Long version;

    /** 指定操作者账户内部主键。 */
    private Long assignedByAccountId;

    /** 指定或变更原因。 */
    private String changeReason;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
