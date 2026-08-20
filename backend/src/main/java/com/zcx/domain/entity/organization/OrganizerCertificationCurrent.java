package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 每个主办组织一行的认证效力与处理进度当前视图。 */
@Data
public class OrganizerCertificationCurrent {

    @TableId("organizer_ref")
    private String organizerRef;

    private String currentEffectStatus;
    private String currentCertificationRef;
    private String currentCaseRef;
    private LocalDateTime currentValidFrom;
    private LocalDateTime currentValidUntil;
    private String processKind;
    private String processStatus;
    private Long version;
    private LocalDateTime updatedAt;
}
