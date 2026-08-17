package com.zcx.service.identity.impl;

import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.service.identity.CurrentContextService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.common.exception.ApiExceptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 当前上下文只由 MySQL 身份和成员事实解析，不接受客户端声明。 */
@Service
public class CurrentContextServiceImpl implements CurrentContextService {

    private final ObjectProvider<ScopeGuard> scopeGuard;

    public CurrentContextServiceImpl(ObjectProvider<ScopeGuard> scopeGuard) {
        this.scopeGuard = scopeGuard;
    }

    @Override
    public IdentityViews.CurrentContext resolve(UserAccount account) {
        ScopeGuard guard = scopeGuard.getIfAvailable();
        if (guard == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        ScopeGuard.RoleContext roleContext = guard.resolveRole(account.getId());
        IdentityViews.ResourceRef organizer = null;
        if (RoleCodes.ORGANIZER_ADMIN.equals(roleContext.roleCode())
                || RoleCodes.ORGANIZER_STAFF.equals(roleContext.roleCode())) {
            OrganizerMemberRecord member = roleContext.currentMembers().get(0);
            organizer = new IdentityViews.ResourceRef("organizer", member.getOrganizerRef());
        }
        return new IdentityViews.CurrentContext(account.getAccountRef(), roleContext.roleCode(),
                organizer, null, null, true);
    }
}
