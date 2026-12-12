package com.zcx.service.identity.impl;

import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.service.identity.CurrentContextService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.common.exception.ApiExceptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 当前上下文只由 MySQL 身份和成员事实解析，不接受客户端声明。 */
@Service
public class CurrentContextServiceImpl implements CurrentContextService {

    private final ObjectProvider<ScopeGuard> scopeGuard;
    private final ObjectProvider<MerchantCertificationQueryMapper> merchantQueryMapper;

    @Autowired
    public CurrentContextServiceImpl(ObjectProvider<ScopeGuard> scopeGuard,
                                     ObjectProvider<MerchantCertificationQueryMapper> merchantQueryMapper) {
        this.scopeGuard = scopeGuard;
        this.merchantQueryMapper = merchantQueryMapper;
    }

    public CurrentContextServiceImpl(ObjectProvider<ScopeGuard> scopeGuard) {
        this(scopeGuard, null);
    }

    @Override
    public IdentityViews.CurrentContext resolve(Long accountId, String accountRef) {
        ScopeGuard guard = scopeGuard.getIfAvailable();
        if (guard == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        ScopeGuard.RoleContext roleContext = guard.resolveApprovedRole(accountId);
        IdentityViews.ResourceRef organizer = null;
        boolean scopeConfirmed = true;
        if (RoleCodes.ORGANIZER_ADMIN.equals(roleContext.roleCode())
                || RoleCodes.ORGANIZER_STAFF.equals(roleContext.roleCode())) {
            int memberCount = roleContext.currentMembers() == null ? 0 : roleContext.currentMembers().size();
            if (memberCount > 1) {
                throw ApiExceptions.contextUnavailable();
            }
            if (memberCount == 1) {
                OrganizerMemberRecord member = roleContext.currentMembers().get(0);
                organizer = new IdentityViews.ResourceRef("organizer", member.getOrganizerRef());
            } else {
                // 尚未加入组织的受控新建组织角色允许登录以完成首次改密与发现/接受组织邀请；
                // 访问需要组织范围的业务接口仍由 ScopeGuard.resolveRole 拒绝。
                scopeConfirmed = false;
            }
        }
        String merchantRef = null;
        if (RoleCodes.FOOD_MERCHANT.equals(roleContext.roleCode()) && merchantQueryMapper != null) {
            MerchantCertificationQueryMapper mapper = merchantQueryMapper.getIfAvailable();
            if (mapper != null) {
                MerchantEntity merchant = mapper.selectMerchantByAccount(accountId);
                if (merchant != null) {
                    merchantRef = merchant.getMerchantRef();
                }
            }
        }
        boolean passwordChangeRequired = roleContext.account() != null
                && roleContext.account().isMustChangePassword();
        return new IdentityViews.CurrentContext(accountRef, roleContext.roleCode(),
                organizer, null, null, scopeConfirmed, merchantRef, passwordChangeRequired);
    }
}
