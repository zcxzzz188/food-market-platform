package com.zcx.mapper.closeout;

import com.zcx.domain.entity.closeout.CloseoutRecords.*;
import com.zcx.domain.vo.closeout.CloseoutViews.PublicParticipation;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MarketCloseoutMapper {
    Counts counts(String marketRef);
    String certificationSnapshot(@Param("marketRef") String marketRef,@Param("now") LocalDateTime now);
    int factCount(String marketRef);
    Completion completion(String marketRef);
    Check check(String checkRef);
    List<Check> checks(String marketRef);
    int insertCheck(Check check);
    int insertCompletion(Completion item);
    int updateCompletion(@Param("item") Completion item,@Param("expected") long expected);
    int settleCloseoutTodos(@Param("marketRef") String marketRef,@Param("actor") Long actor);
    int settlePublicationTodos(@Param("ref") String ref,@Param("actor") Long actor);
    Publication publication(String publicationRef);
    Publication byOnsite(String onsiteRef);
    int insertPublication(Publication item);
    int updatePublication(@Param("item") Publication item,@Param("expected") long expected);
    int insertPublicationHistory(PublicationHistory item);
    List<PublicationHistory> publicationHistory(String publicationRef);
    List<PublicParticipation> publicParticipations(String marketRef);
    List<AllocatedPublicationCandidate> allocatedCandidates(String marketRef);
}
