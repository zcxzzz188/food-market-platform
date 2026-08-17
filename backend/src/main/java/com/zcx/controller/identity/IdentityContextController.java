package com.zcx.controller.identity;

import com.zcx.common.api.ApiResponse;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.identity.CurrentContextService;
import com.zcx.common.exception.ApiExceptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前身份和最小范围上下文读取。 */
@RestController
@RequestMapping("/api/v1/me")
public class IdentityContextController {

    private final ObjectProvider<CurrentContextService> currentContextService;
    private final ObjectProvider<UserAccountMapper> userAccountMapper;

    public IdentityContextController(ObjectProvider<CurrentContextService> currentContextService,
                                     ObjectProvider<UserAccountMapper> userAccountMapper) {
        this.currentContextService = currentContextService;
        this.userAccountMapper = userAccountMapper;
    }

    @GetMapping("/context")
    public ApiResponse<IdentityViews.CurrentContext> context(
            @AuthenticationPrincipal SecurityPrincipal principal) {
        SecurityPrincipal current = SecurityPrincipalSupport.require(principal);
        UserAccountMapper mapper = userAccountMapper.getIfAvailable();
        CurrentContextService service = currentContextService.getIfAvailable();
        if (mapper == null || service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        UserAccount account = mapper.selectById(current.accountId());
        if (account == null) {
            throw ApiExceptions.unauthenticated();
        }
        return ApiResponse.of(service.resolve(account));
    }
}
