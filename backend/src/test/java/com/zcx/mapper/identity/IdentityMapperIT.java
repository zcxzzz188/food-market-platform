package com.zcx.mapper.identity;

import com.zcx.domain.entity.identity.BusinessRole;
import com.zcx.domain.entity.identity.UserAccount;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("it")
class IdentityMapperIT extends com.zcx.support.IsolatedTestDatabaseGuard {

    private static final Set<String> APPROVED_ROLE_CODES = Set.of(
            "PLATFORM_ADMIN",
            "PLATFORM_CERT_REVIEWER",
            "ORGANIZER_ADMIN",
            "ORGANIZER_STAFF",
            "FOOD_MERCHANT");

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private BusinessRoleMapper businessRoleMapper;

    @Autowired
    private AccountRoleMapper accountRoleMapper;

    @Test
    void readsIdentityTablesAndMapsApprovedBusinessRoles() {
        assertNotNull(userAccountMapper);
        assertNotNull(businessRoleMapper);
        assertNotNull(accountRoleMapper);

        assertTrue(userAccountMapper.selectCount(null) >= 0);
        assertTrue(accountRoleMapper.selectCount(null) >= 0);

        List<BusinessRole> roles = businessRoleMapper.selectList(null);
        assertEquals(5, roles.size());
        assertEquals(
                APPROVED_ROLE_CODES,
                roles.stream().map(BusinessRole::getRoleCode).collect(Collectors.toUnmodifiableSet()));
        assertTrue(roles.stream().allMatch(role -> role.getId() != null && role.getId() > 0));
        assertTrue(roles.stream().allMatch(role -> role.getRoleName() != null && !role.getRoleName().isBlank()));
        assertTrue(roles.stream().allMatch(BusinessRole::isEffective));
        assertTrue(roles.stream().allMatch(role -> role.getCreatedAt() != null));
        assertTrue(roles.stream().allMatch(role -> role.getUpdatedAt() != null));
    }

    @Test
    void insertsUserAccountAndReturnsAutoIncrementedIdentifier() {
        UserAccount account = new UserAccount();
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
        account.setLoginIdentifier("verify-002-" + UUID.randomUUID());
        account.setAccountRef("acct_" + UUID.randomUUID().toString().replace("-", ""));
        account.setPasswordHash("hash-not-secret");
        account.setAccountStatusCode("ACTIVE");
        account.setCreatedAt(now);
        account.setUpdatedAt(now);

        try {
            assertEquals(1, userAccountMapper.insert(account));
            assertNotNull(account.getId());
            assertTrue(account.getId() > 0);

            UserAccount persisted = userAccountMapper.selectById(account.getId());
            assertNotNull(persisted);
            assertEquals(account.getLoginIdentifier(), persisted.getLoginIdentifier());
            assertEquals(account.getAccountStatusCode(), persisted.getAccountStatusCode());
        } finally {
            if (account.getId() != null) {
                assertEquals(1, userAccountMapper.deleteById(account.getId()));
            }
        }
    }
}
