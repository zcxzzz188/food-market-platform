package com.zcx.service.admission;

import com.zcx.domain.dto.admission.AdmissionRequests;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

public interface ActivityAdmissionService {
    ServiceResult<AdmissionViews.Application> draft(SecurityPrincipal principal, String marketRef, String key);
    AdmissionViews.Application get(SecurityPrincipal principal, String ref);
    AdmissionViews.ApplicationList list(SecurityPrincipal principal, String marketRef, AdmissionRequests.Query query);
    AdmissionViews.HistoryList history(SecurityPrincipal principal, String ref, AdmissionRequests.Query query);
    ServiceResult<AdmissionViews.Application> submit(SecurityPrincipal principal, String ref, AdmissionRequests.Submission request, String key);
    ServiceResult<AdmissionViews.Application> updateMaterials(SecurityPrincipal principal, String ref, AdmissionRequests.Submission request, String key);
    ServiceResult<AdmissionViews.Application> check(SecurityPrincipal principal, String ref, AdmissionRequests.Command request, String key);
    ServiceResult<AdmissionViews.Application> confirm(SecurityPrincipal principal, String ref, AdmissionRequests.Command request, String key);
    ServiceResult<AdmissionViews.Application> withdraw(SecurityPrincipal principal, String ref, AdmissionRequests.Command request, String key);
    ServiceResult<AdmissionViews.Application> review(SecurityPrincipal principal, String ref, AdmissionRequests.Review request, String key);
    ServiceResult<AdmissionViews.Application> correction(SecurityPrincipal principal, String ref, AdmissionRequests.Correction request, String key);
    ServiceResult<AdmissionViews.Application> special(SecurityPrincipal principal, String ref, AdmissionRequests.Special request, String key);
    ServiceResult<AdmissionViews.Application> decide(SecurityPrincipal principal, String ref, AdmissionRequests.Decision request, String key);
    ServiceResult<AdmissionViews.Application> reassess(SecurityPrincipal principal, String ref, AdmissionRequests.Command request, String key);
    void marketBasisChanged(SecurityPrincipal principal, String marketRef);
    AdmissionViews.Application checkBeforeExecution(SecurityPrincipal principal, String ref);
    byte[] file(SecurityPrincipal principal, String ref, String materialRef, String fileRef);
}
