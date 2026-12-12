package com.zcx.mapper.organization;

import com.zcx.domain.entity.organization.OrganizerCertificationMaterial;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织认证材料元数据和追加版本边界。 */
@Mapper
public interface OrganizerCertificationMaterialMapper {

    int insert(OrganizerCertificationMaterial item);

    List<OrganizerCertificationMaterial> listByCase(@Param("caseRef") String caseRef);

    OrganizerCertificationMaterial selectByRefAndOrganizer(
            @Param("materialRef") String materialRef,
            @Param("organizerRef") String organizerRef);

    Long selectMaxVersion(@Param("caseRef") String caseRef,
                          @Param("materialCode") String materialCode);

    int countByOrganizerAndObjectRef(@Param("organizerRef") String organizerRef,
                                     @Param("objectRef") String objectRef);
}
