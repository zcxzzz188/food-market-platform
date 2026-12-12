package com.zcx.mapper.merchant;

import com.zcx.domain.entity.merchant.CertificationMaterialEntity;
import com.zcx.domain.entity.merchant.MerchantCertificationEntity;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.query.merchant.ActiveReviewerRecord;
import com.zcx.domain.query.merchant.MerchantMaterialFileRecord;
import com.zcx.domain.query.merchant.MerchantSummaryRecord;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MerchantCertificationQueryMapper {
    Long selectMerchantIdByCertRef(@Param("certRef") String certRef);

    MerchantEntity selectMerchantByIdForUpdate(@Param("merchantId") Long merchantId);

    MerchantEntity selectMerchantByRef(@Param("merchantRef") String merchantRef);

    MerchantEntity selectMerchantByAccount(@Param("accountId") Long accountId);

    boolean existsOtherMerchantByIdentityFingerprint(@Param("fingerprint") String fingerprint,
                                                     @Param("excludeMerchantId") Long excludeMerchantId);

    List<MerchantSummaryRecord> listMerchants(@Param("accountId") Long accountId,
                                              @Param("registrationStatusCode") String registrationStatusCode,
                                              @Param("processStatusCode") String processStatusCode,
                                              @Param("merchantTypeCode") String merchantTypeCode,
                                              @Param("sortBy") String sortBy);

    List<ActiveReviewerRecord> listActiveReviewers(@Param("now") LocalDateTime now);

    ActiveReviewerRecord selectActiveReviewerByAccountId(@Param("accountId") Long accountId,
                                                         @Param("now") LocalDateTime now);

    ActiveReviewerRecord selectAssignedReviewerForRefs(@Param("resourceRefs") List<String> resourceRefs);

    MerchantEntity selectMerchantByAccountForUpdate(@Param("accountId") Long accountId);

    MerchantEntity selectMerchantByRefForUpdate(@Param("merchantRef") String merchantRef);

    Long selectReviewerAccountId(@Param("now") LocalDateTime now);

    Long selectActiveReviewerAccountIdByRef(@Param("accountRef") String accountRef,
                                            @Param("now") LocalDateTime now);

    Long selectPlatformAdminAccountId(@Param("now") LocalDateTime now);

    boolean existsActiveReviewerDuty(@Param("accountId") Long accountId,
                                     @Param("resourceRef") String resourceRef);

    MerchantCertificationEntity selectCurrentSubjectForUpdate(@Param("merchantId") Long merchantId);

    MerchantCertificationEntity selectCurrentSubject(@Param("merchantId") Long merchantId);

    MerchantCertificationEntity selectSubjectByRefForUpdate(@Param("subjectRef") String subjectRef);

    MerchantCertificationEntity selectCurrentQualificationForUpdate(@Param("merchantId") Long merchantId);

    MerchantCertificationEntity selectCurrentQualification(@Param("merchantId") Long merchantId);

    MerchantCertificationEntity selectQualificationByRefForUpdate(@Param("qualificationRef") String qualificationRef);

    String selectMerchantTypeByQualification(@Param("qualificationId") Long qualificationId);

    List<CertificationMaterialEntity> selectMaterialsBySubject(@Param("certificationId") Long certificationId);

    List<CertificationMaterialEntity> selectMaterialsByQualification(@Param("certificationId") Long certificationId);

    List<MerchantMaterialFileRecord> selectMaterialFilesBySubject(@Param("certificationId") Long certificationId);

    List<MerchantMaterialFileRecord> selectMaterialFilesByQualification(@Param("certificationId") Long certificationId);

    MerchantMaterialFileRecord selectAuthorizedMaterialFile(@Param("merchantId") Long merchantId,
                                                            @Param("fileRef") String fileRef);

    int updateMerchant(@Param("item") MerchantEntity item, @Param("expectedVersion") Long expectedVersion);

    int updateSubject(@Param("item") MerchantCertificationEntity item, @Param("expectedVersion") Long expectedVersion);

    int updateQualification(@Param("item") MerchantCertificationEntity item, @Param("expectedVersion") Long expectedVersion);
}
