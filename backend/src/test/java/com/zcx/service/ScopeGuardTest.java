package com.zcx.service;

import com.zcx.common.exception.BusinessException;
import com.zcx.domain.query.identity.CurrentRoleRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.mapper.identity.AccountRoleMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.impl.ScopeGuardImpl;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScopeGuardTest {

    private final UserAccountMapper userAccountMapper = mock(UserAccountMapper.class);
    private final AccountRoleMapper accountRoleMapper = mock(AccountRoleMapper.class);
    private final OrganizerMapper organizerMapper = mock(OrganizerMapper.class);
    private final FoodMarketMapper foodMarketMapper = mock(FoodMarketMapper.class);
    private final OrganizerMemberMapper organizerMemberMapper = mock(OrganizerMemberMapper.class);
    private final MarketAuthorizationMapper marketAuthorizationMapper = mock(MarketAuthorizationMapper.class);
    private ScopeGuard guard;

    @BeforeEach
    void setUp() {
        guard = new ScopeGuardImpl(userAccountMapper, accountRoleMapper, organizerMapper,
                foodMarketMapper, organizerMemberMapper, marketAuthorizationMapper);
        UserAccount account = new UserAccount();
        account.setId(1L);
        account.setAccountRef("acct_0123456789abcdef0123456789abcdef");
        account.setAccountStatusCode("ACTIVE");
        when(userAccountMapper.selectById(1L)).thenReturn(account);
        CurrentRoleRecord role = new CurrentRoleRecord();
        role.setRoleCode(RoleCodes.ORGANIZER_ADMIN);
        when(accountRoleMapper.selectCurrentRoles(eq(1L), any(LocalDateTime.class))).thenReturn(List.of(role));
        OrganizerMemberRecord member = new OrganizerMemberRecord();
        member.setId(10L);
        member.setOrganizerId(100L);
        member.setOrganizerRef("org_0123456789abcdef0123456789abcdef");
        member.setCurrent(true);
        when(organizerMemberMapper.selectCurrentByAccount(eq(1L), any(LocalDateTime.class)))
                .thenReturn(List.of(member));
        OrganizerMember entity = new OrganizerMember();
        entity.setId(10L);
        entity.setOrganizerId(100L);
        entity.setAccountId(1L);
        entity.setCurrent(true);
        when(organizerMemberMapper.selectByIdAndOrganizer(10L, 100L)).thenReturn(entity);
    }

    @Test
    void hidesMarketFromAnotherOrganizerWithNeutralNotFound() {
        when(foodMarketMapper.selectByRefAndOrganizer("mkt_abcdef0123456789abcdef0123456789", 100L))
                .thenReturn(null);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> guard.requireMarketAdmin(new SecurityPrincipal(1L,
                        "acct_0123456789abcdef0123456789abcdef", "fam_0123456789abcdef0123456789abcdef"),
                        "mkt_abcdef0123456789abcdef0123456789"));
        assertEquals("FORBIDDEN_OR_NOT_FOUND", exception.getErrorCode().name());
    }
}
