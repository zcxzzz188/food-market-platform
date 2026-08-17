package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 组织租户范围锚点；本 Slice 不承载组织生命周期。 */
@Data
public class Organizer {

    /** 数据库内部组织主键。 */
    @TableId("organizer_id")
    private Long id;

    /** 对外组织引用。 */
    private String organizerRef;

    /** 最小显示名称。 */
    private String displayName;

    /** 受控初始化来源账户；系统初始化时可为空。 */
    private Long createdByAccountId;

    /** 锚点元数据版本。 */
    private Long version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
