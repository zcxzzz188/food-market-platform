package com.zcx.mapper.onsite;

import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.entity.onsite.OnsiteRecords.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OnsiteMapper {
    String closeoutState(@Param("marketRef") String marketRef);
    Policy policy(@Param("marketRef") String marketRef, @Param("lock") boolean lock);
    int insertPolicy(Policy policy);
    int updatePolicy(@Param("item") Policy policy, @Param("expected") Long expected);
    int insertBooth(Booth item);
    Booth booth(@Param("ref") String ref);
    List<Booth> booths(@Param("marketId") Long marketId);
    List<AccessibleMarket> accessibleMarkets(@Param("organizerId") Long organizerId,
                                             @Param("accountId") Long accountId,
                                             @Param("organizerAdmin") boolean organizerAdmin,
                                             @Param("now") LocalDateTime now);
    List<Long> onsiteHostRecipients(@Param("organizerId") Long organizerId,
                                    @Param("marketId") Long marketId,
                                    @Param("now") LocalDateTime now);
    List<AllocationCandidate> allocationCandidates(@Param("marketId") Long marketId);
    Participation participation(@Param("ref") String ref, @Param("lock") boolean lock);
    Participation byApplication(@Param("applicationId") Long applicationId);
    List<Participation> participations(@Param("marketId") Long marketId);
    List<Participation> participationsFiltered(@Param("marketId") Long marketId,
                                               @Param("keyword") String keyword,
                                               @Param("asciiKeyword") String asciiKeyword,
                                               @Param("stage") String stage);
    Participation lookupParticipation(@Param("marketId") Long marketId,
                                      @Param("code") String code,
                                      @Param("asciiCode") String asciiCode);
    List<Participation> participationsOwned(@Param("accountId") Long accountId);
    int insertParticipation(Participation item);
    int updateParticipation(@Param("item") Participation item, @Param("expected") Long expected);
    Allocation currentAllocation(@Param("onsiteId") Long onsiteId);
    int insertAllocation(Allocation item);
    int retireAllocation(@Param("onsiteId") Long onsiteId);
    Inspection inspection(@Param("ref") String ref);
    List<Inspection> inspections(@Param("onsiteId") Long onsiteId);
    int insertInspection(Inspection item);
    Rectification rectification(@Param("ref") String ref, @Param("lock") boolean lock);
    List<Rectification> rectifications(@Param("onsiteId") Long onsiteId);
    int insertRectification(Rectification item);
    int updateRectification(@Param("item") Rectification item, @Param("expected") Long expected);
    int insertFact(Fact item);
    List<Fact> facts(@Param("onsiteId") Long onsiteId);
    FileMetadataEntity freshFile(@Param("ref") String ref, @Param("owner") Long owner);
    FileMetadataEntity evidence(@Param("onsiteId") Long onsiteId, @Param("factRef") String factRef, @Param("fileRef") String fileRef);
    int insertEvidence(@Param("factId") Long factId, @Param("fileId") Long fileId);
    int bindFile(@Param("fileId") Long fileId);
    int settleTodos(@Param("prefix") String prefix, @Param("actor") Long actor);
}
