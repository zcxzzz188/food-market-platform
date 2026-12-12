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
                                 boolean scopeConfirmed,
                                 String merchantRef,
                                 boolean passwordChangeRequired) {
        public CurrentContext(String accountRef,
                              String role,
                              ResourceRef organizer,
                              ResourceRef market,
                              ResourceRef currentReviewerAssignment,
                              boolean scopeConfirmed,
                              String merchantRef) {
            this(accountRef, role, organizer, market, currentReviewerAssignment, scopeConfirmed, merchantRef, false);
        }

        public CurrentContext(String accountRef,
                              String role,
                              ResourceRef organizer,
                              ResourceRef market,
                              ResourceRef currentReviewerAssignment,
                              boolean scopeConfirmed) {
            this(accountRef, role, organizer, market, currentReviewerAssignment, scopeConfirmed, null, false);
        }
    }

    public record AuthResponse(String accessToken,
                               String tokenType,
                               long expiresIn,
                               CurrentContext context) {
    }
}
