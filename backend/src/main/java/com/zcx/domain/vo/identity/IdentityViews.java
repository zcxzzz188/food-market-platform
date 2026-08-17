package com.zcx.domain.vo.identity;

/** IAM 对外最小视图。 */
public final class IdentityViews {

    private IdentityViews() {
    }

    public record ResourceRef(String type, String ref) {
    }

    public record CurrentContext(String accountRef,
                                 String role,
                                 ResourceRef organizer,
                                 ResourceRef market,
                                 ResourceRef currentReviewerAssignment,
                                 boolean scopeConfirmed) {
    }

    public record AuthResponse(String accessToken,
                               String tokenType,
                               long expiresIn,
                               CurrentContext context) {
    }
}
