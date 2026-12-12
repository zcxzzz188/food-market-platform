package com.zcx.mapper.admission;

import com.zcx.domain.entity.admission.AdmissionRecords.*;
import com.zcx.domain.entity.file.FileMetadataEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ActivityAdmissionMapper {
    com.zcx.domain.query.market.ReviewerAssignmentRecord currentResponsible(@Param("marketId") Long marketId,
            @Param("organizerId") Long organizerId, @Param("now") LocalDateTime now);
    int insertApplication(Application item);
    int insertCheck(Check item);
    int insertMaterial(Material item);
    int insertReview(Review item);
    int insertSpecial(Special item);
    int insertDecision(Decision item);
    int insertTransition(Transition item);
    int insertFileLink(FileLink item);
    Application selectApplication(@Param("ref") String ref, @Param("lock") boolean lock);
    Application selectCurrent(@Param("marketId") Long marketId, @Param("merchantId") Long merchantId);
    List<Application> listApplications(@Param("marketId") Long marketId, @Param("merchantId") Long merchantId, @Param("status") String status);
    List<String> selectAffectedApplications(@Param("marketId") Long marketId);
    int updateApplication(@Param("item") Application item, @Param("expectedVersion") Long expectedVersion);
    Check latestCheck(@Param("applicationId") Long applicationId);
    Check checkBefore(@Param("applicationId") Long applicationId, @Param("at") LocalDateTime at);
    List<Material> materials(@Param("applicationId") Long applicationId, @Param("materialVersion") Long materialVersion);
    List<FileLink> files(@Param("applicationId") Long applicationId);
    FileMetadataEntity freshFile(@Param("ref") String ref, @Param("owner") Long owner);
    FileMetadataEntity materialFile(@Param("applicationId") Long applicationId, @Param("materialRef") String materialRef, @Param("ref") String ref);
    int bindFile(@Param("id") Long id, @Param("now") LocalDateTime now);
    List<Review> reviews(@Param("applicationId") Long applicationId);
    List<Special> specials(@Param("applicationId") Long applicationId);
    List<Decision> decisions(@Param("applicationId") Long applicationId);
    List<Transition> transitions(@Param("applicationId") Long applicationId);
    int retireSpecial(@Param("applicationId") Long applicationId);
    int retireDecision(@Param("applicationId") Long applicationId);
    int decisionEffect(@Param("applicationId") Long applicationId, @Param("effect") String effect);
    long subjectCursor(@Param("merchantId") Long merchantId);
    long qualificationCursor(@Param("merchantId") Long merchantId);
    long organizerCursor(@Param("organizerId") Long organizerId);
    Long organizerAdmin(@Param("organizerId") Long organizerId, @Param("now") LocalDateTime now);
    int settleTodos(@Param("applicationRef") String applicationRef, @Param("actor") Long actor, @Param("now") LocalDateTime now, @Param("state") String state);
    PublicationConsent selectPublicationConsent(@Param("applicationId") Long applicationId);
    int insertPublicationConsent(PublicationConsent item);
    int updatePublicationConsent(@Param("item") PublicationConsent item, @Param("expectedVersion") Long expectedVersion);
    int withdrawPublicationConsent(@Param("applicationId") Long applicationId, @Param("reason") String reason, @Param("now") LocalDateTime now);
}
