package com.zcx.service.identity;

import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.vo.identity.IdentityViews;

/** 解析当前单一固定角色和最小组织上下文。 */
public interface CurrentContextService {

    IdentityViews.CurrentContext resolve(UserAccount account);
}
