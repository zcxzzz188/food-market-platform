package com.zcx.service.identity;

import com.zcx.domain.dto.identity.ChangePasswordRequest;
import com.zcx.domain.dto.identity.CreateManagedAccountRequest;
import com.zcx.domain.dto.organization.CreateOrganizerRequest;
import com.zcx.domain.vo.identity.AccountGovernanceViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** R-01 本人改密、受控开户与创建组织最小闭环服务边界。 */
public interface AccountGovernanceService {

    /** 仅供受控服务调用；无新增 HTTP 入口。 */
    ServiceResult<String> revokeRole(SecurityPrincipal principal, String accountRef, String roleCode, String reason, String key);

    ServiceResult<String> disableAccount(SecurityPrincipal principal, String accountRef, String reason, String key);

    AccountGovernanceViews.PasswordChangedVO changeMyPassword(SecurityPrincipal principal,
                                                              ChangePasswordRequest request,
                                                              HttpServletRequest httpRequest,
                                                              HttpServletResponse httpResponse);

    ServiceResult<AccountGovernanceViews.ManagedAccountVO> createManagedAccount(SecurityPrincipal principal,
                                                                                CreateManagedAccountRequest request,
                                                                                String idempotencyKey);

    ServiceResult<AccountGovernanceViews.OrganizerCreatedVO> createOrganizer(SecurityPrincipal principal,
                                                                             CreateOrganizerRequest request,
                                                                             String idempotencyKey);
}
