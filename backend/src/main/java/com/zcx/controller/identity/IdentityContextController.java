package com.zcx.controller.identity;

import com.zcx.common.api.Result;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.identity.CurrentContextService;
import com.zcx.common.exception.ApiExceptions;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前身份和最小范围上下文读取。 */
@RestController
@RequestMapping("/api/v1/me")
public class IdentityContextController {

    @Resource
    private ObjectProvider<CurrentContextService> currentContextService;

    @GetMapping("/context")
    public Result<IdentityViews.CurrentContext> context(
            @AuthenticationPrincipal SecurityPrincipal principal) {
        SecurityPrincipal current = SecurityPrincipalSupport.require(principal);
        CurrentContextService service = currentContextService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return Result.success(service.resolve(current.accountId(), current.accountRef()));
    }
}
