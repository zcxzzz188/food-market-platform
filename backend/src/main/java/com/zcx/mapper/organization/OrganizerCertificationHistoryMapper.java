package com.zcx.mapper.organization;

import com.zcx.domain.entity.organization.OrganizerCertificationHistory;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织认证领域历史追加和资源限定读取边界。 */
@Mapper
public interface OrganizerCertificationHistoryMapper {

    int insert(OrganizerCertificationHistory item);

    List<OrganizerCertificationHistory> listByOrganizer(
            @Param("organizerRef") String organizerRef);
}
