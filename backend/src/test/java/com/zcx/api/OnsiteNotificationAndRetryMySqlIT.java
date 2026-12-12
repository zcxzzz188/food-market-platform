package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.zcx.common.exception.BusinessException;
import com.zcx.service.notice.EmailChannelClient;
import com.zcx.service.notice.NoticeService;
import com.zcx.mapper.notice.NotificationMapper;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 正式现场来源和邮件重试交错；复用现有隔离库、真实 HTTP 和撤权夹具。 */
class OnsiteNotificationAndRetryMySqlIT extends RevocationNotificationMySqlIT {
    @MockitoSpyBean NotificationMapper followupMapper;

    private void proof(String label, Object detail) throws Exception {
        assertEquals("food_market_platform_test", db.queryForObject("SELECT DATABASE()", String.class));
        System.out.println("T168_EVIDENCE " + label + " " + json.writeValueAsString(detail));
    }

    private String notice(String sourcePattern, String type) {
        List<String> refs = db.queryForList("SELECT notification_ref FROM notification WHERE source_event_key LIKE ? AND notification_type_code=?", String.class, sourcePattern, type);
        assertEquals(1, refs.size(), sourcePattern);
        return refs.get(0);
    }

    private void assertMerchantReceipt(Scene s, String ref) {
        boolean visible = false;
        for (JsonNode item : call(s, "GET", "/me/notifications?pageNum=1&pageSize=100", actor(s, "merchant"), null, 200).path("records")) {
            if (ref.equals(item.path("notificationRef").asText())) { visible = true; }
        }
        assertTrue(visible, "Formal notification must be in the merchant inbox: " + ref);
        Map<String, Object> row = db.queryForMap("SELECT recipient_account_id,organizer_id,market_id FROM notification WHERE notification_ref=?", ref);
        assertEquals(num(actor(s, "merchant"), "id"), ((Number) row.get("recipient_account_id")).longValue());
        assertNull(row.get("organizer_id"));
        assertNull(row.get("market_id"));
    }

    @Test void auditBoothAndEntryOfficialFlowsKeepNotifications() throws Exception {
        Scene s = scene(false);
        String allocated = notice("ONSITE:BOOTH:" + s.site() + ":%", "ONSITE_BOOTH_ALLOCATED");
        String next = invoke(s.host(), "booth", s.f());
        JsonNode current = call(s, "GET", "/onsite-participations/" + s.site(), actor(s, "reviewerA"), null, 200);
        HttpResponse<String> adjustment = raw(s, "/onsite-participations/" + s.site() + "/booth-adjustments", actor(s, "reviewerA"),
                Map.of("expectedVersion", current.path("version").asLong(), "boothRef", next, "reasonSummary", "正式调整通知回归"), key());
        assertEquals(200, adjustment.statusCode(), adjustment.body());
        String adjusted = notice("ONSITE:BOOTH_ADJUST:" + s.site() + ":%", "ONSITE_BOOTH_ALLOCATED");
        HttpResponse<String> reminder = raw(s, "/markets/" + market(s) + "/entry-reminders", actor(s, "adminA"), Map.of("note", "正式入场提醒回归"), key());
        assertEquals(200, reminder.statusCode(), reminder.body());
        assertEquals(1, json.readTree(reminder.body()).path("data").path("sentCount").asInt());
        String entry = notice("ONSITE:ENTRY:" + s.site() + ":%", "PRE_EVENT_ENTRY_REMINDER");
        for (String ref : List.of(allocated, adjusted, entry)) { assertMerchantReceipt(s, ref); }
        proof("official-booth-adjust-entry", Map.of("notifications", List.of(allocated, adjusted, entry), "merchantReceipts", 3,
                "adjustmentRequestId", adjustment.headers().firstValue("X-Request-Id").orElseThrow(),
                "entryRequestId", reminder.headers().firstValue("X-Request-Id").orElseThrow()));
    }

    @Test void auditDueReminderOfficialFlowKeepsNotification() throws Exception {
        Scene s = scene(false);
        invoke(s.host(), "attend", actor(s, "reviewerA"), s.site(), "NORMAL");
        JsonNode inspection = invoke(s.host(), "inspect", actor(s, "reviewerA"), s.site(), "ABNORMAL");
        JsonNode issue = invoke(s.host(), "issue", s.f(), s.site(), inspection.path("inspectionRef").asText(), false);
        String rect = issue.path("rectificationRef").asText();
        String issued = notice("ONSITE:" + rect + ":TODO:%", "ONSITE_RECTIFICATION_ISSUED");
        HttpResponse<String> response = raw(s, "/rectifications/" + rect + "/due-reminders", actor(s, "reviewerA"), Map.of("note", "正式整改催办回归"), key());
        assertEquals(200, response.statusCode(), response.body());
        String due = notice("ONSITE:DUE:" + rect + ":%", "ONSITE_RECTIFICATION_DUE_SOON");
        assertMerchantReceipt(s, issued);
        assertMerchantReceipt(s, due);
        invoke(s.host(), "caseCommand", actor(s, "merchant"), rect, "submissions", Map.of("explanation", "实际提交整改说明", "fileRefs", List.of()));
        assertTrue(count("SELECT COUNT(*) FROM notification WHERE source_event_key LIKE ? AND notification_type_code='ONSITE_RECTIFICATION_SUBMITTED'", "HOST:ONSITE:" + rect + ":%") > 0);
        invoke(s.host(), "caseCommand", actor(s, "reviewerA"), rect, "reviews", Map.of("conclusionCode", "CLOSE", "reasonSummary", "人工复查通过"));
        String reviewed = notice("ONSITE:" + rect + ":REVIEW:%", "ONSITE_RECTIFICATION_REVIEWED");
        assertMerchantReceipt(s, reviewed);
        proof("official-due-and-ordinary-host", Map.of("notifications", List.of(issued, due, reviewed), "merchantReceipts", 3,
                "requestId", response.headers().firstValue("X-Request-Id").orElseThrow(), "hostNotificationPresent", true));
    }

    private String admissionNotice(Scene s) {
        return db.queryForObject("SELECT notification_ref FROM notification WHERE notification_type_code='ACTIVITY_ADMISSION' AND action_path=? AND followup_status_code='PENDING' AND owner_account_id=? ORDER BY notification_id DESC LIMIT 1", String.class,
                "/activity-applications/" + str(s.raw(), "app"), num(actor(s, "reviewerA"), "id"));
    }

    private Map<String, Object> facts(String ref) {
        return db.queryForMap("SELECT owner_account_id,recipient_account_id,read_at,confirmed_at,confirm_note,reach_state_code,followup_status_code,followup_channel_code,followup_note,followup_by_account_id,followup_at,version FROM notification WHERE notification_ref=?", ref);
    }

    private int attempts(String ref) {
        return db.queryForObject("SELECT d.attempt_count FROM notification_channel_delivery d JOIN notification n ON n.notification_id=d.notification_id WHERE n.notification_ref=? AND d.channel_code='EMAIL'", Integer.class, ref);
    }

    @FunctionalInterface private interface DuringMail { void run() throws Exception; }

    private HttpResponse<String> pausedRetry(Scene s, String ref, EmailChannelClient.EmailDeliveryResult result, DuringMail during) throws Exception {
        CountDownLatch sending = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true), activeTransaction = new AtomicBoolean(true);
        var pool = Executors.newSingleThreadExecutor();
        doAnswer(inv -> {
            EmailChannelClient.EmailMessage message = inv.getArgument(0);
            if (ref.equals(message.notificationRef()) && first.compareAndSet(true, false)) {
                activeTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
                sending.countDown();
                assertTrue(release.await(20, TimeUnit.SECONDS));
                return result == null ? inv.callRealMethod() : result;
            }
            return inv.callRealMethod();
        }).when(email).send(any());
        try {
            var retry = pool.submit(() -> raw(s, "/notifications/" + ref + "/retry-email", actor(s, "reviewerA"), null, null));
            assertTrue(sending.await(15, TimeUnit.SECONDS), "Retry must reach the actual email entry");
            assertFalse(activeTransaction.get(), "SMTP must run outside any database transaction");
            during.run();
            assertEquals(0, count("SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID AND l.ENGINE=w.ENGINE WHERE l.OBJECT_SCHEMA=DATABASE() AND l.OBJECT_NAME='notification'"));
            release.countDown();
            return retry.get(20, TimeUnit.SECONDS);
        } finally { release.countDown(); pool.shutdownNow(); reset(email); }
    }

    private EmailChannelClient.EmailDeliveryResult accepted() {
        return new EmailChannelClient.EmailDeliveryResult("SENT", "测试邮件通道受理；不代表已读", null, null, now(), null);
    }

    @Test void auditSlowRetryDoesNotHoldNotificationLockDuringSmtp() throws Exception {
        Scene s = scene(true);
        String ref = admissionNotice(s), memberRef = member(s);
        int beforeAttempts = attempts(ref);
        HttpResponse<String> response = pausedRetry(s, ref, null, () -> {
            HttpResponse<String> revoked = raw(s, memberPath(s, memberRef), actor(s, "adminA"), revokeBody(0), key());
            assertEquals(200, revoked.statusCode(), revoked.body());
            assertEquals(0, count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1", memberRef));
            assertEquals(num(actor(s, "adminA"), "id"), ((Number) facts(ref).get("owner_account_id")).longValue());
        });
        // 已发送事实已提交；失权调用人不能再读取跟进结果。
        assertEquals(404, response.statusCode(), response.body());
        assertEquals(beforeAttempts + 1, attempts(ref));
        assertEquals("PENDING", facts(ref).get("followup_status_code"));
        proof("slow-retry-member-revocation", Map.of("smtpInTransaction", false, "revocationCompletedWhileSmtpHeld", true,
                "retryHttp", response.statusCode(), "channelAttemptCommitted", true, "current", facts(ref),
                "requestId", response.headers().firstValue("X-Request-Id").orElseThrow()));
    }

    @Test void auditSuccessfulRetryWithUnchangedAuthorityResolvesFollowup() throws Exception {
        Scene s = scene(true);
        String ref = admissionNotice(s);
        int beforeAttempts = attempts(ref);
        HttpResponse<String> response = pausedRetry(s, ref, accepted(), () -> { });
        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> after = facts(ref);
        assertEquals("RESOLVED", after.get("followup_status_code"));
        assertEquals("EMAIL_RETRIED", after.get("followup_channel_code"));
        assertEquals(num(actor(s, "reviewerA"), "id"), ((Number) after.get("followup_by_account_id")).longValue());
        assertEquals(beforeAttempts + 1, attempts(ref));
        assertNull(after.get("read_at"));
        assertNull(after.get("confirmed_at"));
        proof("successful-retry", after);
    }

    @Test void auditSuccessfulRetryPreservesReadAndConfirmationVersions() throws Exception {
        for (String action : List.of("read", "confirm")) {
            Scene s = scene(true);
            String ref = admissionNotice(s);
            Map<String, Object> before = facts(ref);
            HttpResponse<String> response = pausedRetry(s, ref, accepted(), () -> {
                assertEquals(200, raw(s, "/me/notifications/" + ref + "/" + action, actor(s, "merchant"), null, null).statusCode());
            });
            assertEquals(200, response.statusCode(), response.body());
            Map<String, Object> after = facts(ref);
            assertNotNull(after.get("read_at"));
            assertEquals("confirm".equals(action) ? "CONFIRMED" : "READ", after.get("reach_state_code"));
            if ("confirm".equals(action)) { assertNotNull(after.get("confirmed_at")); }
            assertEquals("PENDING", after.get("followup_status_code"));
            assertEquals(((Number) before.get("version")).longValue() + 1, ((Number) after.get("version")).longValue());
            proof("retry-preserves-" + action, after);
        }
    }

    @Test void auditSuccessfulRetryDoesNotOverwriteManualResolution() throws Exception {
        Scene s = scene(true);
        String ref = admissionNotice(s);
        HttpResponse<String> response = pausedRetry(s, ref, accepted(), () -> {
            assertEquals(200, raw(s, "/notifications/" + ref + "/followup", actor(s, "adminA"),
                    Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "邮件等待期间已人工联系"), null).statusCode());
        });
        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> after = facts(ref);
        assertEquals("RESOLVED", after.get("followup_status_code"));
        assertEquals("MANUAL_CONTACT", after.get("followup_channel_code"));
        assertEquals("邮件等待期间已人工联系", after.get("followup_note"));
        assertEquals(num(actor(s, "adminA"), "id"), ((Number) after.get("followup_by_account_id")).longValue());
        proof("retry-preserves-manual-resolution", after);
    }

    @Test void auditSuccessfulRetryAfterScopeRevocationRecordsMailWithoutCompletingTransferredDuty() throws Exception {
        Scene s = scene(true);
        String ref = admissionNotice(s), auth = authorization(s, "APPLICATION_REVIEW_ASSIST");
        int beforeAttempts = attempts(ref);
        HttpResponse<String> response = pausedRetry(s, ref, accepted(), () -> {
            assertEquals(200, raw(s, "/markets/" + market(s) + "/authorizations/" + auth + "/revoke", actor(s, "adminA"), revokeBody(0), key()).statusCode());
            call(s, "GET", "/me/context", actor(s, "reviewerA"), null, 200);
        });
        assertEquals(404, response.statusCode(), response.body());
        assertEquals(beforeAttempts + 1, attempts(ref));
        Map<String, Object> after = facts(ref);
        assertEquals("PENDING", after.get("followup_status_code"));
        assertNull(after.get("followup_channel_code"));
        assertEquals(num(actor(s, "adminA"), "id"), ((Number) after.get("owner_account_id")).longValue());
        assertEquals("SENT", db.queryForObject("SELECT d.status_code FROM notification_channel_delivery d JOIN notification n ON n.notification_id=d.notification_id WHERE n.notification_ref=? AND d.channel_code='EMAIL'", String.class, ref));
        proof("successful-mail-after-scope-revocation", Map.of("retryHttp", response.statusCode(), "current", after));
    }

    @Test void auditRetryChecksCurrentCallerBeforeSending() throws Exception {
        Scene s = scene(true);
        String ref = admissionNotice(s);
        clearInvocations(email);
        for (String caller : List.of("adminB", "platformReviewer", "merchant")) {
            int expected = "merchant".equals(caller) ? 403 : 404;
            assertEquals(expected, raw(s, "/notifications/" + ref + "/retry-email", actor(s, caller), null, null).statusCode());
        }
        verify(email, never()).send(any());
    }

    @Test void auditMalformedSourceAndWrongTenantRemainRejected() throws Exception {
        Scene s = scene(false);
        long before = count("SELECT COUNT(*) FROM notification");
        for (String source : List.of("ONSITE:BOOTH:missing:v1", "ONSITE:ENTRY:" + s.site() + ":bad", "HOST:ONSITE:missing:1")) {
            assertThrows(BusinessException.class, () -> notices.createPostCommitNotification(new NoticeService.NotificationCommand(
                    num(actor(s, "merchant"), "id"), null, null, source, "PRE_EVENT_ENTRY_REMINDER", "拒绝错误来源", "保留解析保护", num(actor(s, "reviewerA"), "id"))));
        }
        Long otherOrganizer = db.queryForObject("SELECT organizer_id FROM organizer_member WHERE account_id=? AND is_current=1", Long.class, num(actor(s, "adminB"), "id"));
        assertThrows(BusinessException.class, () -> notices.createPostCommitNotification(new NoticeService.NotificationCommand(
                num(actor(s, "merchant"), "id"), otherOrganizer, num(s.f(), "marketAId"),
                "ONSITE:BOOTH:" + s.site() + ":v1", "ONSITE_BOOTH_ALLOCATED", "拒绝跨租户来源", "真实归属不匹配", num(actor(s, "reviewerA"), "id"))));
        assertEquals(before, count("SELECT COUNT(*) FROM notification"));
    }

    @Test void auditHostAttendanceSourceRemainsSupported() throws Exception {
        Scene s = scene(false);
        invoke(s.host(), "attend", actor(s, "reviewerA"), s.site(), "MANUAL_MISSING");
        assertTrue(count("SELECT COUNT(*) FROM notification WHERE source_event_key LIKE ? AND notification_type_code='TODO_REVIEW_REMINDER'", "HOST:ONSITE:" + s.site() + ":ATTENDANCE:%") > 0);
    }

    private String onsiteFollowup(Scene s) {
        invoke(s.host(), "attend", actor(s, "reviewerA"), s.site(), "MANUAL_MISSING");
        return db.queryForObject("SELECT notification_ref FROM notification WHERE source_event_key LIKE ? AND notification_type_code='TODO_REVIEW_REMINDER' AND recipient_account_id=? AND followup_status_code='PENDING'", String.class,
                "HOST:ONSITE:" + s.site() + ":ATTENDANCE:%", num(actor(s, "adminA"), "id"));
    }

    private void revokeScope(Scene s, String scope) {
        HttpResponse<String> response = raw(s, "/markets/" + market(s) + "/authorizations/" + authorization(s, scope) + "/revoke",
                actor(s, "adminA"), revokeBody(0), key());
        assertEquals(200, response.statusCode(), response.body());
    }

    @Test void auditManualFollowupRejectsScopeRevokedBeforeCoordination() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        CountDownLatch beforeCoordination = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> doAnswer(inv -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            if (first.compareAndSet(true, false)) {
                beforeCoordination.countDown();
                assertTrue(release.await(20, TimeUnit.SECONDS));
            }
            return inv.callRealMethod();
        }).when(delivery).prepareFollowup(any(), eq(ref)));
        var pool = Executors.newSingleThreadExecutor();
        try {
            var manual = pool.submit(() -> raw(s, "/notifications/" + ref + "/followup", actor(s, "reviewerA"),
                    Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "撤权提交后须重新判权"), null));
            assertTrue(beforeCoordination.await(15, TimeUnit.SECONDS));
            revokeScope(s, "ONSITE_OPERATION_ASSIST");
            call(s, "GET", "/onsite-participations/" + s.site(), actor(s, "reviewerA"), null, 404);
            Map<String, Object> transferred = facts(ref);
            assertEquals(num(actor(s, "adminA"), "id"), ((Number) transferred.get("owner_account_id")).longValue());
            assertEquals("PENDING", transferred.get("followup_status_code"));
            assertEquals(1L, ((Number) transferred.get("version")).longValue());
            long auditCount = count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?", ref);
            release.countDown();
            HttpResponse<String> response = manual.get(20, TimeUnit.SECONDS);
            assertEquals(404, response.statusCode(), response.body());
            assertEquals(404001, json.readTree(response.body()).path("code").asInt());
            assertEquals(transferred, facts(ref));
            assertEquals(auditCount, count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?", ref));
            assertEquals(0, count("SELECT COUNT(*) FROM audit_log WHERE target_ref=? AND action_code='NOTICE_FOLLOWUP_RESOLVED'", ref));
            proof("T173-revocation-first", Map.of("manualHttp", response.statusCode(), "current", facts(ref),
                    "noCompletionAudit", true, "requestId", response.headers().firstValue("X-Request-Id").orElseThrow()));
        } finally { release.countDown(); pool.shutdownNow(); reset(delivery); }
    }

    @Test void auditManualFollowupKeepsCoordinationUntilCommitBeforeRevocation() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        String onsiteAuthorization = authorization(s, "ONSITE_OPERATION_ASSIST");
        Map<String, Object> before = facts(ref);
        CountDownLatch beforeResult = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        var delegate = mockingDetails(followupMapper).getMockCreationSettings().getDefaultAnswer();
        doAnswer(inv -> {
            if (first.compareAndSet(true, false)) {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                beforeResult.countDown();
                assertTrue(release.await(20, TimeUnit.SECONDS));
            }
            return delegate.answer(inv);
        }).when(followupMapper).selectFollowupViewByRef(eq(ref), eq(num(actor(s, "reviewerA"), "id")),
                any(), anyBoolean(), anyBoolean(), anyBoolean(), any());
        var pool = Executors.newFixedThreadPool(2);
        try {
            var manual = pool.submit(() -> raw(s, "/notifications/" + ref + "/followup", actor(s, "reviewerA"),
                    Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "先合法完成再撤权"), null));
            assertTrue(beforeResult.await(15, TimeUnit.SECONDS));
            assertEquals(before, facts(ref), "人工写入在结果读取前尚未提交");
            assertEquals(0, count("SELECT COUNT(*) FROM audit_log WHERE target_ref=? AND action_code='NOTICE_FOLLOWUP_RESOLVED'", ref));
            var revoke = pool.submit(() -> {
                revokeScope(s, "ONSITE_OPERATION_ASSIST");
                return true;
            });
            awaitLock("business_role");
            assertFalse(revoke.isDone(), "撤权必须等待人工事务提交");
            release.countDown();
            HttpResponse<String> response = manual.get(20, TimeUnit.SECONDS);
            assertEquals(200, response.statusCode(), response.body());
            assertTrue(revoke.get(20, TimeUnit.SECONDS));
            Map<String, Object> after = facts(ref);
            assertEquals("RESOLVED", after.get("followup_status_code"));
            assertEquals("MANUAL_CONTACT", after.get("followup_channel_code"));
            assertEquals("先合法完成再撤权", after.get("followup_note"));
            assertEquals(num(actor(s, "reviewerA"), "id"), ((Number) after.get("followup_by_account_id")).longValue());
            assertEquals(before.get("owner_account_id"), after.get("owner_account_id"));
            assertEquals(((Number) before.get("version")).longValue() + 1, ((Number) after.get("version")).longValue());
            assertEquals(1, count("SELECT COUNT(*) FROM audit_log WHERE target_ref=? AND action_code='NOTICE_FOLLOWUP_RESOLVED'", ref));
            assertEquals(0, count("SELECT COUNT(*) FROM market_authorization WHERE authorization_ref=? AND is_current=1", onsiteAuthorization));
            assertEquals(1, count("SELECT COUNT(*) FROM market_authorization WHERE authorization_ref=? AND is_current=1", authorization(s, "APPLICATION_REVIEW_ASSIST")));
            call(s, "GET", "/onsite-participations/" + s.site(), actor(s, "reviewerA"), null, 404);
            proof("T173-manual-first", Map.of("manualHttp", response.statusCode(), "realMysqlWait", true,
                    "table", "business_role", "current", after, "requestId", response.headers().firstValue("X-Request-Id").orElseThrow()));
        } finally { release.countDown(); pool.shutdownNow(); reset(followupMapper); }
    }

    @Test void auditManualFollowupAuditFailureRollsBackAndPreparationRequiresTransaction() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,
                () -> delivery.prepareFollowup(new com.zcx.security.SecurityPrincipal(num(actor(s, "reviewerA"), "id"), "unused", "unused"), ref));
        Map<String, Object> before = facts(ref);
        long auditCount = count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?", ref);
        String trigger = "t173_manual_audit_" + key();
        db.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON audit_log FOR EACH ROW BEGIN IF NEW.action_code='NOTICE_FOLLOWUP_RESOLVED' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T173 required audit failure'; END IF; END");
        try {
            HttpResponse<String> response = raw(s, "/notifications/" + ref + "/followup", actor(s, "reviewerA"),
                    Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "审计失败须整笔回滚"), null);
            assertTrue(response.statusCode() >= 400, response.body());
            assertEquals(before, facts(ref));
            assertEquals(auditCount, count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?", ref));
            proof("T173-required-audit-rollback", Map.of("http", response.statusCode(), "factsUnchanged", true,
                    "auditUnchanged", true, "mandatoryProxyEnforced", true));
        } finally { db.execute("DROP TRIGGER " + trigger); }
        assertEquals(200, raw(s, "/notifications/" + ref + "/followup", actor(s, "reviewerA"),
                Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "解除故障后合法完成"), null).statusCode());
    }

    @Test void auditManualSpecificScopeTimeWindowCannotUseOtherAuthorization() throws Exception {
        for (String mode : List.of("EXPIRED", "FUTURE")) {
            Scene s = scene(false);
            String ref = onsiteFollowup(s);
            String dates = "EXPIRED".equals(mode)
                    ? "effective_at=UTC_TIMESTAMP(6)-INTERVAL 2 DAY,expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 DAY"
                    : "effective_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY,expires_at=UTC_TIMESTAMP(6)+INTERVAL 2 DAY";
            db.update("UPDATE market_authorization SET " + dates + " WHERE authorization_ref=?", authorization(s, "ONSITE_OPERATION_ASSIST"));
            assertStaffFollowupQueries(s, ref, false);
            assertManualFollowup(s, ref, false);
            Map<String, Object> before = facts(ref);
            int attemptCount = attempts(ref);
            clearInvocations(email);
            assertEquals(404, raw(s, "/notifications/" + ref + "/retry-email", actor(s, "reviewerA"), null, null).statusCode());
            assertEquals(attemptCount, attempts(ref));
            assertEquals(before, facts(ref));
            verify(email, never()).send(any());
            proof("T173-scope-time-window", Map.of("mode", mode, "retryHttp", 404, "attemptDelta", 0));
        }
    }

    @Test void auditRetryCannotUseUnrelatedRemainingAuthorizationForOnsiteFollowup() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        revokeScope(s, "ONSITE_OPERATION_ASSIST");
        call(s, "GET", "/onsite-participations/" + s.site(), actor(s, "reviewerA"), null, 404);
        assertEquals(1, count("SELECT COUNT(*) FROM market_authorization WHERE authorization_ref=? AND is_current=1", authorization(s, "APPLICATION_REVIEW_ASSIST")));
        assertEquals(num(actor(s, "adminA"), "id"), ((Number) facts(ref).get("owner_account_id")).longValue());
        Map<String, Object> before = facts(ref);
        int beforeAttempts = attempts(ref);
        clearInvocations(email);
        HttpResponse<String> response = raw(s, "/notifications/" + ref + "/retry-email", actor(s, "reviewerA"), null, null);
        assertEquals(404, response.statusCode(), response.body());
        assertEquals(404001, json.readTree(response.body()).path("code").asInt());
        assertEquals(beforeAttempts, attempts(ref));
        assertEquals(before, facts(ref));
        verify(email, never()).send(any());
        assertStaffFollowupQueries(s, ref, false);
        assertManualFollowup(s, ref, false);
        proof("T171-before-send-scope-loss", Map.of("retryHttp", response.statusCode(), "channelAttemptDelta", 0,
                "current", facts(ref), "requestId", response.headers().firstValue("X-Request-Id").orElseThrow()));
    }

    @Test void auditSlowOnsiteRetryCannotReadResultAfterLosingItsSpecificScope() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        int beforeAttempts = attempts(ref);
        Map<String, Object> transferred = new java.util.HashMap<>();
        HttpResponse<String> response = pausedRetry(s, ref, accepted(), () -> {
            revokeScope(s, "ONSITE_OPERATION_ASSIST");
            call(s, "GET", "/onsite-participations/" + s.site(), actor(s, "reviewerA"), null, 404);
            transferred.putAll(facts(ref));
            assertEquals(num(actor(s, "adminA"), "id"), ((Number) transferred.get("owner_account_id")).longValue());
            assertEquals("PENDING", transferred.get("followup_status_code"));
        });
        assertEquals(404, response.statusCode(), response.body());
        assertEquals(404001, json.readTree(response.body()).path("code").asInt());
        assertEquals(beforeAttempts + 1, attempts(ref));
        assertEquals("SENT", db.queryForObject("SELECT d.status_code FROM notification_channel_delivery d JOIN notification n ON n.notification_id=d.notification_id WHERE n.notification_ref=? AND d.channel_code='EMAIL'", String.class, ref));
        assertEquals(transferred, facts(ref));
        assertStaffFollowupQueries(s, ref, false);
        proof("T171-during-send-scope-loss", Map.of("retryHttp", response.statusCode(), "channelAttemptDelta", 1,
                "smtpInTransaction", false, "beforeFinish", transferred, "afterFinish", facts(ref),
                "requestId", response.headers().firstValue("X-Request-Id").orElseThrow()));
    }

    private void assertStaffFollowupQueries(Scene s, String ref, boolean allowed) {
        JsonNode rows = call(s, "GET", "/notifications/followups?pageNum=1&pageSize=100", actor(s, "reviewerA"), null, 200);
        boolean listed = false;
        for (JsonNode row : rows.path("records")) {
            if (ref.equals(row.path("notificationRef").asText())) { listed = true; }
        }
        assertEquals(allowed, listed, "List filtering must precede pagination");
        long caller = num(actor(s, "reviewerA"), "id");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertEquals(allowed, followupMapper.selectFollowupByRefForUpdate(ref, caller, org(s), false, false, false, now()) != null, "Locked send/manual access");
            assertEquals(allowed, followupMapper.selectFollowupViewByRef(ref, caller, org(s), false, false, false, now()) != null, "Followup detail");
            assertEquals(allowed, followupMapper.selectFollowupViewForRetry(ref, caller, org(s), false, false, false, now()) != null, "Current retry result");
        });
    }

    private void assertManualFollowup(Scene s, String ref, boolean allowed) {
        Map<String, Object> before = facts(ref);
        HttpResponse<String> response = raw(s, "/notifications/" + ref + "/followup", actor(s, "reviewerA"),
                Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "T171 事项权限回归"), null);
        assertEquals(allowed ? 200 : 404, response.statusCode(), response.body());
        if (allowed) { assertEquals("RESOLVED", facts(ref).get("followup_status_code")); }
        else { assertEquals(before, facts(ref)); }
    }

    @Test void auditFollowupScopeMatrixKeepsLegitimatePermissions() throws Exception {
        for (String mode : List.of("DUAL", "ONSITE", "ADMISSION", "ASSIGNMENT")) {
            Scene s = scene(false);
            String siteRef = onsiteFollowup(s), admissionRef = admissionNotice(s);
            long memberId = db.queryForObject("SELECT organizer_member_id FROM organizer_member WHERE member_ref=?", Long.class, member(s));
            // 仅权限矩阵前置：隔离授权与指派分支；不伪造通知、重试或撤权业务结果。
            if (!"DUAL".equals(mode)) {
                db.update("UPDATE market_authorization SET is_current=0,revoked_at=UTC_TIMESTAMP(6) WHERE market_id=? AND organizer_member_id=? AND authorization_scope_code<>? AND is_current=1",
                        num(s.f(), "marketAId"), memberId, "ONSITE".equals(mode) ? "ONSITE_OPERATION_ASSIST" : "ADMISSION".equals(mode) ? "APPLICATION_REVIEW_ASSIST" : "NONE");
            }
            if (List.of("ONSITE", "ADMISSION").contains(mode)) {
                db.update("UPDATE activity_reviewer_assignment SET is_current=0,ended_at=UTC_TIMESTAMP(6) WHERE market_id=? AND organizer_member_id=? AND is_current=1", num(s.f(), "marketAId"), memberId);
            }
            boolean siteAllowed = List.of("DUAL", "ONSITE").contains(mode);
            boolean admissionAllowed = !"ONSITE".equals(mode);
            assertStaffFollowupQueries(s, siteRef, siteAllowed);
            assertStaffFollowupQueries(s, admissionRef, admissionAllowed);
            for (String ref : List.of(siteRef, admissionRef)) {
                boolean allowed = ref.equals(siteRef) ? siteAllowed : admissionAllowed;
                int beforeAttempts = attempts(ref);
                clearInvocations(email);
                HttpResponse<String> response = raw(s, "/notifications/" + ref + "/retry-email", actor(s, "reviewerA"), null, null);
                assertEquals(allowed ? 200 : 404, response.statusCode(), mode + ": " + response.body());
                assertEquals(beforeAttempts + (allowed ? 1 : 0), attempts(ref));
                if (!allowed) { verify(email, never()).send(any()); }
                assertManualFollowup(s, ref, allowed);
            }
            proof("T171-permission-matrix", Map.of("mode", mode, "onsiteAllowed", siteAllowed, "admissionAllowed", admissionAllowed, "fourQueriesChecked", true));
        }
    }

    @Test void auditOwnerAndCreatorCannotBypassSpecificScope() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        revokeScope(s, "ONSITE_OPERATION_ASSIST");
        for (boolean asOwner : List.of(true, false)) {
            // 模拟保留的旧责任/创建人事实，验证 OR 分支不能替代现行事项授权。
            db.update("UPDATE notification SET owner_account_id=?,created_by_account_id=? WHERE notification_ref=?",
                    asOwner ? num(actor(s, "reviewerA"), "id") : null, num(actor(s, "reviewerA"), "id"), ref);
            assertStaffFollowupQueries(s, ref, false);
            int beforeAttempts = attempts(ref);
            clearInvocations(email);
            assertEquals(404, raw(s, "/notifications/" + ref + "/retry-email", actor(s, "reviewerA"), null, null).statusCode());
            assertEquals(beforeAttempts, attempts(ref));
            verify(email, never()).send(any());
            assertManualFollowup(s, ref, false);
        }
        proof("T171-owner-creator-bypass-rejected", Map.of("ownerAndCreatorChecked", true));
    }

    @Test void auditFollowupTenantAndMarketBoundariesAndAdminRemainIntact() throws Exception {
        Scene s = scene(false);
        String ref = onsiteFollowup(s);
        for (String caller : List.of("adminB", "reviewerB")) {
            JsonNode rows = call(s, "GET", "/notifications/followups?pageNum=1&pageSize=100", actor(s, caller), null, 200);
            for (JsonNode row : rows.path("records")) { assertNotEquals(ref, row.path("notificationRef").asText()); }
            assertEquals(404, raw(s, "/notifications/" + ref + "/retry-email", actor(s, caller), null, null).statusCode());
            assertEquals(404, raw(s, "/notifications/" + ref + "/followup", actor(s, caller),
                    Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "跨组织拒绝"), null).statusCode());
        }
        // 仅本场授权前置结束，其它场仍有效；不能借其它场的权限读取此通知。
        db.update("UPDATE market_authorization SET is_current=0,revoked_at=UTC_TIMESTAMP(6) WHERE market_id=? AND organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?) AND is_current=1", num(s.f(), "marketAId"), member(s));
        db.update("UPDATE activity_reviewer_assignment SET is_current=0,ended_at=UTC_TIMESTAMP(6) WHERE market_id=? AND organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?) AND is_current=1", num(s.f(), "marketAId"), member(s));
        assertTrue(count("SELECT COUNT(*) FROM market_authorization WHERE market_id<>? AND organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?) AND is_current=1", num(s.f(), "marketAId"), member(s)) > 0);
        assertStaffFollowupQueries(s, ref, false);
        assertManualFollowup(s, ref, false);
        assertEquals(200, raw(s, "/notifications/" + ref + "/followup", actor(s, "adminA"),
                Map.of("channelCode", "MANUAL_CONTACT", "followupNote", "本组织管理员保留治理"), null).statusCode());
        assertMerchantReceipt(s, notice("ONSITE:BOOTH:" + s.site() + ":%", "ONSITE_BOOTH_ALLOCATED"));
        proof("T171-tenant-market-admin-inbox", Map.of("crossTenantAndMarketRejected", true, "adminAndMerchantPreserved", true));
    }
}
