package com.zcx.mapper.organization;

import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.mapper.identity.UserAccountMapper;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 真实 MySQL 上验证 V2 锚点、复合范围查询和实体投影映射。 */
@SpringBootTest
@ActiveProfiles("it")
class Slice0MapperIT extends com.zcx.support.IsolatedTestDatabaseGuard {

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private OrganizerMapper organizerMapper;

    @Autowired
    private OrganizerMemberMapper organizerMemberMapper;

    @Test
    void insertsAndReadsScopedOrganizerMemberProjection() {
        UserAccount operator = account("operator");
        UserAccount target = account("target");
        Organizer organizer = new Organizer();
        OrganizerMember member = new OrganizerMember();
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
        try {
            assertEquals(1, userAccountMapper.insert(operator));
            assertEquals(1, userAccountMapper.insert(target));

            organizer.setOrganizerRef(ref("org"));
            organizer.setDisplayName("Slice 0 IT 组织");
            organizer.setCreatedByAccountId(operator.getId());
            organizer.setVersion(0L);
            organizer.setCreatedAt(now);
            organizer.setUpdatedAt(now);
            assertEquals(1, organizerMapper.insert(organizer));

            member.setMemberRef(ref("mem"));
            member.setOrganizerId(organizer.getId());
            member.setAccountId(target.getId());
            member.setEffectiveAt(now.minusMinutes(1));
            member.setCurrent(true);
            member.setVersion(0L);
            member.setGrantedByAccountId(operator.getId());
            member.setCreatedAt(now);
            member.setUpdatedAt(now);
            assertEquals(1, organizerMemberMapper.insert(member));

            OrganizerMemberRecord projection = organizerMemberMapper.selectByRefAndOrganizer(
                    member.getMemberRef(), organizer.getId());
            assertNotNull(projection);
            assertEquals(target.getAccountRef(), projection.getAccountRef());
            assertEquals(organizer.getOrganizerRef(), projection.getOrganizerRef());
            assertTrue(organizerMemberMapper.selectCurrentByAccount(target.getId(), now).stream()
                    .anyMatch(row -> member.getMemberRef().equals(row.getMemberRef())));
        } finally {
            if (member.getId() != null) {
                organizerMemberMapper.deleteById(member.getId());
            }
            if (organizer.getId() != null) {
                organizerMapper.deleteById(organizer.getId());
            }
            if (target.getId() != null) {
                userAccountMapper.deleteById(target.getId());
            }
            if (operator.getId() != null) {
                userAccountMapper.deleteById(operator.getId());
            }
        }
    }

    private UserAccount account(String suffix) {
        UserAccount account = new UserAccount();
        account.setAccountRef(ref("acct"));
        account.setLoginIdentifier("slice0-it-" + suffix + "-" + UUID.randomUUID());
        account.setPasswordHash("hash-not-secret");
        account.setAccountStatusCode("ACTIVE");
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
        account.setCreatedAt(now);
        account.setUpdatedAt(now);
        return account;
    }

    private String ref(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }
}
