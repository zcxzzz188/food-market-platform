package com.zcx.service.market.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.market.MarketCommandRequest;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.market.MarketLifecycleHistory;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.market.MarketLifecycleHistoryMapper;
import com.zcx.mapper.market.MarketPublicationHistoryMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketLifecycleEventKeyTest {

    private static final String MARKET_REF = "mkt_0123456789abcdef0123456789abcdef";
    private static final String ORG_REF = "org_0123456789abcdef0123456789abcdef";

    @Test
    void consecutiveLifecycleCommandsProduceDistinctEventKeysForNotificationsAndTodos() {
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        FoodMarketMapper marketMapper = mock(FoodMarketMapper.class);
        MarketApplicationPolicyMapper policyMapper = mock(MarketApplicationPolicyMapper.class);
        MarketLifecycleHistoryMapper lifecycleHistoryMapper = mock(MarketLifecycleHistoryMapper.class);
        MarketPublicationHistoryMapper publicationHistoryMapper = mock(MarketPublicationHistoryMapper.class);
        ActivityReviewerAssignmentMapper assignmentMapper = mock(ActivityReviewerAssignmentMapper.class);
        OrganizerCertificationCurrentMapper certCurrentMapper = mock(OrganizerCertificationCurrentMapper.class);
        IdempotencyGuard idempotencyGuard = mock(IdempotencyGuard.class);
        RequiredAuditService requiredAuditService = mock(RequiredAuditService.class);
        AuditLogMapper auditLogMapper = mock(AuditLogMapper.class);
        TodoService todoService = mock(TodoService.class);
        PostCommitSupportService postCommitSupportService = mock(PostCommitSupportService.class);

        MarketLifecycleServiceImpl service = new MarketLifecycleServiceImpl(
                scopeGuard, marketMapper, policyMapper, lifecycleHistoryMapper, publicationHistoryMapper,
                assignmentMapper, certCurrentMapper, idempotencyGuard, requiredAuditService, auditLogMapper,
                todoService, postCommitSupportService, new ExternalRefGenerator(), new ObjectMapper(),
                mock(ActivityAdmissionService.class));

        SecurityPrincipal principal = new SecurityPrincipal(7591L, "acct_org", "fam_1");
        Organizer organizer = new Organizer();
        organizer.setId(1136L);
        organizer.setOrganizerRef(ORG_REF);

        FoodMarket market = new FoodMarket();
        market.setId(1522L);
        market.setMarketRef(MARKET_REF);
        market.setOrganizerId(1136L);
        market.setDisplayName("测试市集");
        market.setCategoryCode("FOOD_MARKET");
        market.setRegionCode("JINHUA_JINDONG");
        market.setLifecycleStatus("CREATED_NOT_OPEN");
        market.setApplicationStatus("NOT_OPEN");
        market.setPublicStatus("UNPUBLISHED");
        market.setVersion(0L);
        market.setPlannedStartAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(5));
        market.setPlannedEndAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(7));

        ScopeGuard.RoleContext roleCtx = new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of());
        when(scopeGuard.resolveApprovedRole(7591L)).thenReturn(roleCtx);
        when(scopeGuard.requireMarketAdmin(principal, MARKET_REF))
                .thenReturn(new ScopeGuard.MarketScope(roleCtx, organizer, market, null, null));
        when(marketMapper.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(marketMapper.updateSlice1(any(FoodMarket.class), anyLong())).thenReturn(1);
        when(lifecycleHistoryMapper.insert(any(MarketLifecycleHistory.class))).thenReturn(1);

        MarketApplicationPolicy policy = new MarketApplicationPolicy();
        policy.setMarketRef(MARKET_REF);
        policy.setConditionCodes("[\"BASIC_HYGIENE\"]");
        policy.setMaterialCategoryCodes("[\"MAT-ACT-001\"]");
        when(policyMapper.selectByMarketRef(MARKET_REF)).thenReturn(policy);

        OrganizerCertificationCurrent cert = new OrganizerCertificationCurrent();
        cert.setOrganizerRef(ORG_REF);
        cert.setCurrentEffectStatus("APPROVED_VALID");
        cert.setCurrentValidFrom(LocalDateTime.now(ZoneOffset.UTC).minusDays(1));
        cert.setCurrentValidUntil(LocalDateTime.now(ZoneOffset.UTC).plusDays(30));
        when(certCurrentMapper.selectByOrganizerRefForUpdate(ORG_REF)).thenReturn(cert);

        ReviewerAssignmentRecord reviewer = new ReviewerAssignmentRecord();
        reviewer.setAssignmentRef("asg_0123456789abcdef0123456789abcdef");
        when(assignmentMapper.selectCurrentByMarket(1522L, 1136L)).thenReturn(reviewer);

        AuditLog audit = new AuditLog();
        audit.setAuditRef("aud_0123456789abcdef0123456789abcdef");
        when(auditLogMapper.selectRecentIdempotency(anyString(), anyString(), any(LocalDateTime.class))).thenReturn(audit);
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenAnswer(inv -> new IdempotencyGuard.Decision(inv.getArgument(0), "hash", "fp", false, null));

        MarketCommandRequest openReq = new MarketCommandRequest();
        openReq.setExpectedVersion(0L);
        openReq.setReason("开放报名");
        service.command(principal, MARKET_REF, "APPLICATION_OPEN", openReq, "idem-open");

        MarketCommandRequest stopReq = new MarketCommandRequest();
        stopReq.setExpectedVersion(1L);
        stopReq.setReason("截止报名");
        service.command(principal, MARKET_REF, "APPLICATION_STOP", stopReq, "idem-stop");

        ArgumentCaptor<PostCommitSupportService.CommittedEvent> noticeCaptor =
                ArgumentCaptor.forClass(PostCommitSupportService.CommittedEvent.class);
        verify(postCommitSupportService, times(2)).schedule(noticeCaptor.capture());
        List<PostCommitSupportService.CommittedEvent> events = noticeCaptor.getAllValues();

        String key1 = events.get(0).notifications().get(0).sourceEventKey();
        String key2 = events.get(1).notifications().get(0).sourceEventKey();
        assertEquals(MARKET_REF + ":APPLICATION_OPEN:v1", key1);
        assertEquals(MARKET_REF + ":APPLICATION_STOP:v2", key2);
        assertNotEquals(key1, key2);

        ArgumentCaptor<TodoService.TodoCommand> todoCaptor = ArgumentCaptor.forClass(TodoService.TodoCommand.class);
        verify(todoService, times(2)).createRequired(todoCaptor.capture());
        assertEquals(MARKET_REF + ":APPLICATION_OPEN:v1", todoCaptor.getAllValues().get(0).sourceEventKey());
        assertEquals(MARKET_REF + ":APPLICATION_STOP:v2", todoCaptor.getAllValues().get(1).sourceEventKey());
    }
}
