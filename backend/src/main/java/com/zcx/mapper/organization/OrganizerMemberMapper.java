package com.zcx.mapper.organization;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.organization.OrganizerMember;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织成员当前视图与撤回事实持久化边界。 */
@Mapper
public interface OrganizerMemberMapper extends BaseMapper<OrganizerMember> {

    OrganizerMemberRecord selectByRefAndOrganizer(@Param("memberRef") String memberRef,
                                                   @Param("organizerId") Long organizerId);

    OrganizerMemberRecord selectRecordForUpdate(@Param("memberRef") String memberRef,
                                                @Param("organizerId") Long organizerId);

    List<OrganizerMemberRecord> selectCurrentByAccount(@Param("accountId") Long accountId,
                                                       @Param("now") LocalDateTime now);

    List<OrganizerMemberRecord> selectCurrentRowsByAccount(@Param("accountId") Long accountId);

    List<OrganizerMemberRecord> selectCurrentRowsForUpdate(@Param("accountId") Long accountId);

    OrganizerMember selectCurrentEntityByOrganizerAndAccount(@Param("organizerId") Long organizerId,
                                                             @Param("accountId") Long accountId,
                                                             @Param("now") LocalDateTime now);

    List<OrganizerMemberRecord> listByOrganizer(@Param("organizerId") Long organizerId);

    OrganizerMember selectByRefAndOrganizerForUpdate(@Param("memberRef") String memberRef,
                                                      @Param("organizerId") Long organizerId);

    OrganizerMember selectByIdAndOrganizer(@Param("id") Long id,
                                           @Param("organizerId") Long organizerId);

    int revoke(@Param("id") Long id,
               @Param("expectedVersion") Long expectedVersion,
               @Param("revokedByAccountId") Long revokedByAccountId,
               @Param("revokedAt") LocalDateTime revokedAt,
               @Param("reason") String reason,
               @Param("updatedAt") LocalDateTime updatedAt);
}
