package com.zcx.mapper.organization;

import com.zcx.domain.entity.organization.OrganizerCertificationCase;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织认证案件追加记录与并发锁边界。 */
@Mapper
public interface OrganizerCertificationCaseMapper {

    OrganizerCertificationCase selectByRefAndOrganizerForUpdate(
            @Param("caseRef") String caseRef,
            @Param("organizerRef") String organizerRef);

    OrganizerCertificationCase selectCurrentForUpdate(@Param("organizerRef") String organizerRef);

    int insert(OrganizerCertificationCase item);

    int update(@Param("item") OrganizerCertificationCase item,
               @Param("expectedVersion") Long expectedVersion);
}
