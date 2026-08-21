package com.zcx.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.file.CertificationMaterialFileLinkEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CertificationMaterialFileLinkMapper extends BaseMapper<CertificationMaterialFileLinkEntity> {

    @Select("SELECT EXISTS (SELECT 1 FROM merchant_certification_material m "
            + "INNER JOIN merchant_subject_certification sc ON sc.subject_certification_id = m.subject_certification_id "
            + "AND m.subject_certification_id IS NOT NULL "
            + "INNER JOIN merchant merchant ON merchant.merchant_id = sc.merchant_id "
            + "WHERE m.merchant_material_id = #{merchantMaterialId} AND merchant.account_id = #{accountId}) "
            + "OR EXISTS (SELECT 1 FROM merchant_certification_material m "
            + "INNER JOIN merchant_qualification_certification qc ON qc.qualification_certification_id = m.qualification_certification_id "
            + "AND m.qualification_certification_id IS NOT NULL "
            + "INNER JOIN merchant merchant ON merchant.merchant_id = qc.merchant_id "
            + "WHERE m.merchant_material_id = #{merchantMaterialId} AND merchant.account_id = #{accountId})")
    boolean existsOwnedMaterial(@Param("merchantMaterialId") Long merchantMaterialId,
                                 @Param("accountId") Long accountId);
}
