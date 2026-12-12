package com.zcx.domain.vo.identity;

import java.time.LocalDateTime;

/** 账号与组织受控治理最小闭环对外视图（严禁包含任何密码或哈希字段）。 */
public final class AccountGovernanceViews {

    private AccountGovernanceViews() {
    }

    public record PasswordChangedVO(String accountRef,
                                    LocalDateTime passwordUpdatedAt,
                                    boolean sessionsRevoked) {
    }

    public record ManagedAccountVO(String accountRef,
                                   String loginIdentifier,
                                   String roleCode,
                                   String accountStatus,
                                   String organizerRef,
                                   String memberRef,
                                   boolean mustChangePassword,
                                   LocalDateTime createdAt) {
    }

    public record OrganizerCreatedVO(String organizerRef,
                                     String displayName,
                                     String adminAccountRef,
                                     String adminMemberRef,
                                     LocalDateTime createdAt) {
    }
}
