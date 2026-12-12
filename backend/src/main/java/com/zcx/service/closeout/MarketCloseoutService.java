package com.zcx.service.closeout;

import com.zcx.domain.dto.closeout.CloseoutRequests;
import com.zcx.domain.vo.closeout.CloseoutViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

public interface MarketCloseoutService {
    CloseoutViews.Completion completion(SecurityPrincipal p,String marketRef);
    ServiceResult<CloseoutViews.Completion> check(SecurityPrincipal p,String marketRef,CloseoutRequests.Command r,String key);
    ServiceResult<CloseoutViews.Completion> finish(SecurityPrincipal p,String marketRef,CloseoutRequests.Command r,String key,boolean minimal);
    CloseoutViews.Page<CloseoutViews.Check> history(SecurityPrincipal p,String marketRef,CloseoutRequests.Query q);
    CloseoutViews.Publication publication(SecurityPrincipal p,String onsiteRef);
    ServiceResult<CloseoutViews.Publication> propose(SecurityPrincipal p,String onsiteRef,CloseoutRequests.Publication r,String key);
    ServiceResult<CloseoutViews.Publication> confirm(SecurityPrincipal p,String ref,CloseoutRequests.Command r,String key);
    ServiceResult<CloseoutViews.Publication> decide(SecurityPrincipal p,String ref,CloseoutRequests.PublicationDecision r,String key);
    CloseoutViews.Page<CloseoutViews.PublicationHistory> publicationHistory(SecurityPrincipal p,String ref,CloseoutRequests.Query q);
    CloseoutViews.Page<CloseoutViews.PublicParticipation> publicList(String marketRef,CloseoutRequests.Query q);
    CloseoutViews.BatchPreview batchPreview(SecurityPrincipal p,String marketRef);
    ServiceResult<CloseoutViews.BatchPublishResult> batchPublish(SecurityPrincipal p,String marketRef,CloseoutRequests.BatchPublish r,String key);
    ServiceResult<CloseoutViews.Publication> merchantWithdraw(SecurityPrincipal p,String ref,CloseoutRequests.Command r,String key);
    ServiceResult<CloseoutViews.ConsentWithdrawResult> merchantWithdrawConsent(SecurityPrincipal p,String applicationRef,CloseoutRequests.ConsentWithdraw r,String key);
    void withdrawPublicationForConsentRevocation(SecurityPrincipal p,Long applicationId,String reasonSummary,boolean wasConsentGranted);
}
