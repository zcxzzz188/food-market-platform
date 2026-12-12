package com.zcx.domain.dto.notice;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 当前用户通知查询参数。 */
@Data
public class NotificationQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;

    private Boolean unread;

    private String reachState;

    private String followupStatus;
}
