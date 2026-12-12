package com.zcx.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.file.CertificationMaterialFileLinkEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CertificationMaterialFileLinkMapper extends BaseMapper<CertificationMaterialFileLinkEntity> {
    @Select("SELECT EXISTS (SELECT 1 FROM onsite_evidence_link WHERE file_metadata_id=#{fileMetadataId})")
    boolean existsOnsiteBinding(@Param("fileMetadataId") Long fileMetadataId);
    @Select("SELECT EXISTS (SELECT 1 FROM activity_material_file_link WHERE file_metadata_id=#{fileMetadataId})")
    boolean existsActivityBinding(@Param("fileMetadataId") Long fileMetadataId);

    @Select("SELECT EXISTS (SELECT 1 FROM merchant_certification_material m "
            + "INNER JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id = m.certification_id "
            + "AND m.certification_id IS NOT NULL "
            + "INNER JOIN merchant merchant ON merchant.merchant_id = sc.merchant_id "
            + "WHERE m.merchant_material_id = #{merchantMaterialId} AND merchant.account_id = #{accountId}) "
            + "OR EXISTS (SELECT 1 FROM merchant_certification_material m "
            + "INNER JOIN merchant_certification qc ON qc.cert_kind_code='QUALIFICATION' AND qc.certification_id = m.certification_id "
            + "AND m.certification_id IS NOT NULL "
            + "INNER JOIN merchant merchant ON merchant.merchant_id = qc.merchant_id "
            + "WHERE m.merchant_material_id = #{merchantMaterialId} AND merchant.account_id = #{accountId})")
    boolean existsOwnedMaterial(@Param("merchantMaterialId") Long merchantMaterialId,
                                 @Param("accountId") Long accountId);
}
