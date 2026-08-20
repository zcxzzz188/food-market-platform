package com.zcx.mapper.organization;

import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.query.organization.OrganizerCertificationGovernanceRecord;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织认证当前视图的 MySQL 持久化边界。 */
@Mapper
public interface OrganizerCertificationCurrentMapper {

    OrganizerCertificationCurrent selectByOrganizerRef(@Param("organizerRef") String organizerRef);

    OrganizerCertificationCurrent selectByOrganizerRefForUpdate(@Param("organizerRef") String organizerRef);

    int insert(OrganizerCertificationCurrent item);

    int update(@Param("item") OrganizerCertificationCurrent item,
               @Param("expectedVersion") Long expectedVersion);

    List<OrganizerCertificationGovernanceRecord> listGovernance(
            @Param("effectStatus") String effectStatus,
            @Param("processKind") String processKind,
            @Param("processStatus") String processStatus);
}
