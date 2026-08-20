package com.zcx.service.organization;

import com.zcx.domain.dto.organization.OrganizerCertificationDecisionRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationHistoryQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationInvalidationRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationSubmissionRequest;
import com.zcx.domain.vo.organization.OrganizerCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;
import java.util.List;

/** Slice 1 组织资质效力、案件过程和材料对象的应用服务边界。 */
public interface OrganizerCertificationService {

    OrganizerCertificationViews.GovernanceListVO listGovernance(
            SecurityPrincipal principal, OrganizerCertificationQueryDTO query);

    OrganizerCertificationViews.Certification get(SecurityPrincipal principal, String organizerRef);

    OrganizerCertificationViews.HistoryListVO history(SecurityPrincipal principal,
                                                       String organizerRef,
                                                       OrganizerCertificationHistoryQueryDTO query);

    ServiceResult<OrganizerCertificationViews.Certification> submit(
            SecurityPrincipal principal,
            String organizerRef,
            String caseKind,
            OrganizerCertificationSubmissionRequest request,
            List<MaterialUpload> uploads,
            String idempotencyKey);

    ServiceResult<OrganizerCertificationViews.Certification> decide(
            SecurityPrincipal principal,
            String organizerRef,
            OrganizerCertificationDecisionRequest request,
            String idempotencyKey);

    ServiceResult<OrganizerCertificationViews.Certification> invalidate(
            SecurityPrincipal principal,
            String organizerRef,
            OrganizerCertificationInvalidationRequest request,
            String idempotencyKey);

    MaterialAccess authorizeMaterial(SecurityPrincipal principal,
                                     String organizerRef,
                                     String materialRef);

    record MaterialUpload(String materialCode, Long materialVersion, byte[] content, String mime) {
    }

    record MaterialAccess(String objectRef, String mime, long sizeBytes) {
    }
}
