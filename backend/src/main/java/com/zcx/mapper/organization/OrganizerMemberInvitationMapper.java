package com.zcx.mapper.organization;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.organization.OrganizerMemberInvitation;
import com.zcx.domain.query.organization.OrganizerInvitationRecord;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 主办组织成员邀请持久化访问边界。 */
@Mapper
public interface OrganizerMemberInvitationMapper extends BaseMapper<OrganizerMemberInvitation> {

    boolean existsActivePending(@Param("organizerId") Long organizerId,
                                @Param("targetAccountId") Long targetAccountId,
                                @Param("now") LocalDateTime now);

    OrganizerMemberInvitation selectByCodeHashForUpdate(@Param("inviteCodeHash") String inviteCodeHash);

    OrganizerInvitationRecord selectViewByRef(@Param("invitationRef") String invitationRef);

    List<OrganizerInvitationRecord> listByOrganizer(@Param("organizerId") Long organizerId);

    List<OrganizerInvitationRecord> listByTargetAccount(@Param("targetAccountId") Long targetAccountId);

    int markAccepted(@Param("id") Long id,
                     @Param("expectedVersion") Long expectedVersion,
                     @Param("acceptedAt") LocalDateTime acceptedAt,
                     @Param("acceptedByAccountId") Long acceptedByAccountId,
                     @Param("resultingMemberRef") String resultingMemberRef,
                     @Param("updatedAt") LocalDateTime updatedAt);
}
