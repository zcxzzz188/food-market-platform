package com.zcx.domain.query.notice;

import java.time.LocalDateTime;
import lombok.Data;

/** 待办列表查询投影。 */
@Data
public class TodoRecord {

    private Long id;
    private String todoRef;
    private String todoTypeCode;
    private String todoStateCode;
    private String title;
    private String summary;
    private LocalDateTime dueAt;
    private LocalDateTime acknowledgedAt;
    private LocalDateTime completedAt;
    private Long organizerId;
    private Long marketId;
    private String marketRef;
    private String sourceEventKey;
    private Long version;
}
