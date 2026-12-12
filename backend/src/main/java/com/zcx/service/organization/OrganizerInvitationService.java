package com.zcx.service.organization;

import com.zcx.domain.dto.organization.AcceptOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.CreateOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.OrganizerInvitationQueryDTO;
import com.zcx.domain.vo.organization.OrganizerInvitationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** R-04 主办组织成员邀请发出、查看与被邀请方发现接受最小闭环。 */
public interface OrganizerInvitationService {

    ServiceResult<OrganizerInvitationViews.InvitationCreatedVO> create(SecurityPrincipal principal,
                                                                       String organizerRef,
                                                                       CreateOrganizerInvitationRequest request,
                                                                       String idempotencyKey);

    OrganizerInvitationViews.InvitationListVO listByOrganizer(SecurityPrincipal principal,
                                                              String organizerRef,
                                                              OrganizerInvitationQueryDTO query);

    OrganizerInvitationViews.InvitationListVO listMine(SecurityPrincipal principal,
                                                       OrganizerInvitationQueryDTO query);

    ServiceResult<OrganizerInvitationViews.InvitationVO> accept(SecurityPrincipal principal,
                                                                AcceptOrganizerInvitationRequest request,
                                                                String idempotencyKey);
}
