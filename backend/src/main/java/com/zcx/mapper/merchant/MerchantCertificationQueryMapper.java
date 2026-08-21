package com.zcx.mapper.merchant;

import com.zcx.domain.entity.merchant.CertificationMaterialEntity;
import com.zcx.domain.entity.merchant.QualificationCertificationEntity;
import com.zcx.domain.entity.merchant.SubjectCertificationEntity;
import com.zcx.domain.entity.merchant.MerchantEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MerchantCertificationQueryMapper {
    MerchantEntity selectMerchantByRef(@Param("merchantRef") String merchantRef);

    MerchantEntity selectMerchantByAccountForUpdate(@Param("accountId") Long accountId);

    MerchantEntity selectMerchantByRefForUpdate(@Param("merchantRef") String merchantRef);

    Long selectReviewerAccountId(@Param("now") LocalDateTime now);

    Long selectPlatformAdminAccountId(@Param("now") LocalDateTime now);

    boolean existsActiveReviewerDuty(@Param("accountId") Long accountId,
                                     @Param("resourceRef") String resourceRef);

    SubjectCertificationEntity selectCurrentSubjectForUpdate(@Param("merchantId") Long merchantId);

    SubjectCertificationEntity selectSubjectByRefForUpdate(@Param("subjectRef") String subjectRef);

    QualificationCertificationEntity selectCurrentQualificationForUpdate(@Param("merchantId") Long merchantId);

    QualificationCertificationEntity selectQualificationByRefForUpdate(@Param("qualificationRef") String qualificationRef);

    String selectMerchantTypeByQualification(@Param("qualificationId") Long qualificationId);

    List<CertificationMaterialEntity> selectMaterialsBySubject(@Param("certificationId") Long certificationId);

    List<CertificationMaterialEntity> selectMaterialsByQualification(@Param("certificationId") Long certificationId);

    int updateMerchant(@Param("item") MerchantEntity item, @Param("expectedVersion") Long expectedVersion);

    int updateSubject(@Param("item") SubjectCertificationEntity item, @Param("expectedVersion") Long expectedVersion);

    int updateQualification(@Param("item") QualificationCertificationEntity item, @Param("expectedVersion") Long expectedVersion);
}
