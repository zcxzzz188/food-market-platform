package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.zcx.service.notice.NoticeService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.service.notice.impl.NotificationDeliveryService;
import com.zcx.service.notice.EmailChannelClient;
import com.zcx.domain.dto.common.RevokeRequest;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

/** 撤权通知、取消历史与幂等回归；复用既有隔离 MySQL/HTTP 夹具。 */
class RevocationNotificationMySqlIT extends RevocationCascadeMySqlIT {
    @MockitoSpyBean NotificationDeliveryService delivery;
    @MockitoSpyBean EmailChannelClient email;

    private boolean contains(JsonNode rows,String ref) {
        for(JsonNode row:rows.path("records")) { if(ref.equals(row.path("notificationRef").asText())) { return true; } }
        return false;
    }

    private void assertNoticeAccess(Scene s,String ref) {
        assertTrue(contains(call(s,"GET","/me/notifications?pageNum=1&pageSize=100",actor(s,"merchant"),null,200),ref));
        assertTrue(contains(call(s,"GET","/notifications/followups?pageNum=1&pageSize=100",actor(s,"adminA"),null,200),ref));
        assertFalse(contains(call(s,"GET","/notifications/followups?pageNum=1&pageSize=100",actor(s,"adminB"),null,200),ref));
        assertEquals(404,raw(s,"/notifications/"+ref+"/followup",actor(s,"adminB"),
                Map.of("channelCode","MANUAL_CONTACT","followupNote","跨组织不得接管"),key()).statusCode());
    }
    private Scene unstartedScene() {
        Object host = new Slice5RuntimeMySqlIT();
        for (String field : List.of("db", "json", "jwt", "port")) {
            ReflectionTestUtils.setField(host, field, ReflectionTestUtils.getField(this, field));
        }
        Object fixture = invoke(host, "fixture", false);
        assertEquals("food_market_platform_test", db.queryForObject("SELECT DATABASE()", String.class));
        return new Scene(host, null, fixture, null);
    }

    private void reviewEvidence(String label, Object before, Object after, HttpResponse<String> response) throws Exception {
        System.out.println("T163_REVIEW " + label + " " + json.writeValueAsString(Map.of(
                "before", before, "after", after, "httpStatus", response.statusCode(),
                "requestId", response.headers().firstValue("X-Request-Id").orElse("missing"),
                "response", json.readTree(response.body()))));
    }

    @Test void reviewCanceledPublishedMarketKeepsMinimalHistory() throws Exception {
        Scene s = unstartedScene();
        publish(s);
        JsonNode before = call(s, "GET", "/public/markets/" + market(s), null, null, 200);
        JsonNode internal = call(s, "GET", "/markets/" + market(s), actor(s, "adminA"), null, 200);
        call(s, "POST", "/markets/" + market(s) + "/cancel", actor(s, "adminA"),
                Map.of("expectedVersion", internal.path("marketVersion").asLong(), "reason", "T163 review canceled history"), 200);
        Map<String,Object> after = db.queryForMap("SELECT lifecycle_status,application_status,public_status,version FROM food_market WHERE market_ref=?", market(s));
        assertEquals("CANCELED", after.get("lifecycle_status"));
        assertEquals("PUBLISHED", after.get("public_status"));
        HttpResponse<String> response = send("/public/markets/" + market(s), null, null, null);
        reviewEvidence("canceled-market-history", before, after, response);
        assertEquals(200, response.statusCode(), "An already published canceled market must retain its minimal history");
        assertTrue(json.readTree(response.body()).path("data").path("venueSummary").isNull());
        boolean listed=false;
        for(JsonNode row:call(s,"GET","/public/markets?pageNum=1&pageSize=100",null,null,200).path("records")) {
            if(market(s).equals(row.path("marketRef").asText())) { listed=true; assertTrue(row.path("venueSummary").isNull()); }
        }
        assertTrue(listed);
        assertEquals(0,call(s,"GET","/public/markets/"+market(s)+"/participations",null,null,200).path("total").asInt());
        for(boolean withdraw:List.of(false,true)) {
            Scene hidden=unstartedScene();
            if(withdraw) {
                publish(hidden);
                long version=db.queryForObject("SELECT version FROM food_market WHERE market_ref=?",Long.class,market(hidden));
                call(hidden,"POST","/markets/"+market(hidden)+"/publication",actor(hidden,"adminA"),
                        Map.of("expectedVersion",version,"action","WITHDRAW","reason","保持撤回"),200);
            }
            long version=db.queryForObject("SELECT version FROM food_market WHERE market_ref=?",Long.class,market(hidden));
            call(hidden,"POST","/markets/"+market(hidden)+"/cancel",actor(hidden,"adminA"),
                    Map.of("expectedVersion",version,"reason","取消不产生公开"),200);
            call(hidden,"GET","/public/markets/"+market(hidden),null,null,404);
        }
    }

    private Map<String,Object> admissionNotice(Scene s, String type) {
        String application = str(s.raw(), "app");
        List<Map<String,Object>> rows = db.queryForList(
                "SELECT notification_ref,notification_type_code,organizer_id,market_id,owner_account_id,recipient_account_id,followup_status_code,version FROM notification WHERE action_path=? AND notification_type_code=? AND owner_account_id=? AND followup_status_code='PENDING' ORDER BY notification_id DESC",
                "/activity-applications/" + application, type, num(actor(s, "reviewerA"), "id"));
        assertFalse(rows.isEmpty(), "A real HTTP admission flow must create a pending notice owned by its reviewer");
        return rows.get(0);
    }

    private void checkNoticeTransfer(boolean wholeMember, String type) throws Exception {
        Scene s = scene(true);
        Map<String,Object> before = admissionNotice(s, type);
        String ref = before.get("notification_ref").toString();
        if ("ACTIVITY_ADMISSION".equals(type)) {
            assertNull(before.get("organizer_id"));
            assertNull(before.get("market_id"));
        }
        String path = wholeMember ? memberPath(s, member(s))
                : "/markets/" + market(s) + "/authorizations/" + authorization(s, "APPLICATION_REVIEW_ASSIST") + "/revoke";
        HttpResponse<String> response = raw(s, path, actor(s, "adminA"), revokeBody(0), key());
        assertEquals(200, response.statusCode(), response.body());
        Map<String,Object> after = db.queryForMap(
                "SELECT notification_ref,notification_type_code,organizer_id,market_id,owner_account_id,recipient_account_id,followup_status_code,version FROM notification WHERE notification_ref=?", ref);
        reviewEvidence((wholeMember ? "member" : "authorization") + "-real-" + type, before, after, response);
        assertAll(
                () -> assertEquals(num(actor(s, "adminA"), "id"), ((Number)after.get("owner_account_id")).longValue(), "Pending followup must move to the organization administrator"),
                () -> assertEquals(before.get("recipient_account_id"), after.get("recipient_account_id"), "Original recipient must be preserved"),
                () -> assertEquals("PENDING", after.get("followup_status_code"), "Revocation must preserve followup facts"));
        if("ACTIVITY_ADMISSION".equals(type)) {
            assertNull(after.get("organizer_id")); assertNull(after.get("market_id")); assertNoticeAccess(s,ref);
        }
    }

    @Test void reviewMemberRevocationTransfersRealAdmissionDecisionNotice() throws Exception {
        checkNoticeTransfer(true, "ACTIVITY_ADMISSION");
    }

    @Test void reviewAuthorizationRevocationTransfersRealAdmissionDecisionNotice() throws Exception {
        checkNoticeTransfer(false, "ACTIVITY_ADMISSION");
    }

    @Test void reviewAuthorizationRevocationTransfersRealReviewReminder() throws Exception {
        checkNoticeTransfer(false, "TODO_REVIEW_REMINDER");
    }

    @Test void reviewAuthorizationRevokeReplaySurvivesLaterAccountDisable() throws Exception {
        Scene s = scene(false);
        String path = "/markets/" + market(s) + "/authorizations/" + authorization(s, "APPLICATION_REVIEW_ASSIST") + "/revoke";
        String requestKey = key();
        HttpResponse<String> first = raw(s, path, actor(s, "adminA"), revokeBody(0), requestKey);
        assertEquals(200, first.statusCode(), first.body());
        HttpResponse<String> disabled = raw(s, "/test/account-access", actor(s, "platformAdmin"), accessBody(s, "DISABLE"), key());
        assertEquals(200, disabled.statusCode(), disabled.body());
        long auditBefore = count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?", org(s));
        HttpResponse<String> replay = raw(s, path, actor(s, "adminA"), revokeBody(0), requestKey);
        reviewEvidence("authorization-revoke-replay-after-disable", Map.of("firstStatus", first.statusCode(), "disableStatus", disabled.statusCode()), Map.of("auditUnchanged", auditBefore == count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?", org(s))), replay);
        assertEquals(200, replay.statusCode(), "An already committed request must replay even after the target account is disabled");
        assertEquals(auditBefore, count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?", org(s)));
        assertEquals(409,raw(s,path,actor(s,"adminA"),Map.of("expectedVersion",0,"reason","异体同键"),requestKey).statusCode());
        assertEquals(404,raw(s,path,actor(s,"adminA"),revokeBody(0),key()).statusCode());
    }

    @Test void reviewPostCommitDeliveryCannotInstallARevokedFollowupOwner() throws Exception {
        Scene s = unstartedScene();
        String app = invoke(s.host(), "ready", s.f());
        long oldOwner = num(actor(s, "reviewerA"), "id");
        CountDownLatch delivering = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        var executor = Executors.newSingleThreadExecutor();
        org.mockito.Mockito.doAnswer(invocation -> {
            NoticeService.NotificationCommand command = invocation.getArgument(0);
            if ("ACTIVITY_ADMISSION".equals(command.notificationTypeCode())
                    && Long.valueOf(oldOwner).equals(command.ownerAccountId())
                    && ("/activity-applications/" + app).equals(command.actionPath())) {
                delivering.countDown();
                if (!release.await(20, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Review did not release post-commit delivery");
                }
            }
            return invocation.callRealMethod();
        }).when(notice).createPostCommitNotification(org.mockito.ArgumentMatchers.any());
        try {
            var decision = executor.submit(() -> invoke(s.host(), "decide", s.f(), app, actor(s, "reviewerA"), "ALLOW", 200));
            assertTrue(delivering.await(15, TimeUnit.SECONDS), "Real decision did not reach post-commit notice delivery");
            assertEquals(1, count("SELECT COUNT(*) FROM participation_decision pd JOIN activity_application a ON a.application_id=pd.application_id WHERE a.application_ref=? AND pd.current_marker=1", app), "Decision must already be committed");
            assertEquals(0, count("SELECT COUNT(*) FROM notification WHERE action_path=? AND notification_type_code='ACTIVITY_ADMISSION' AND owner_account_id=?", "/activity-applications/" + app, oldOwner));
            HttpResponse<String> response = raw(s, memberPath(s, member(s)), actor(s, "adminA"), revokeBody(0), key());
            assertEquals(200, response.statusCode(), response.body());
            assertEquals(0, count("SELECT COUNT(*) FROM organizer_member WHERE account_id=? AND organizer_id=? AND is_current=1", oldOwner, org(s)));
            release.countDown();
            decision.get(20, TimeUnit.SECONDS);
            Map<String,Object> after = db.queryForMap("SELECT notification_ref,owner_account_id,recipient_account_id,followup_status_code FROM notification WHERE action_path=? AND notification_type_code='ACTIVITY_ADMISSION' ORDER BY notification_id DESC LIMIT 1", "/activity-applications/" + app);
            reviewEvidence("post-commit-decision-notice-after-member-revocation", Map.of("decisionCommitted", true, "noticeCountBeforeRevocation", 0, "memberRevokedBeforeDelivery", true), after, response);
            assertEquals(num(actor(s, "adminA"), "id"), ((Number)after.get("owner_account_id")).longValue(), "Late notification delivery must resolve a current responsible owner");
        } finally {
            release.countDown();
            executor.shutdownNow();
            org.mockito.Mockito.reset(notice);
        }
    }

    @Test void reviewCreationFirstSerializesWithMemberRevocation() throws Exception {
        Scene s=unstartedScene(); String app=invoke(s.host(),"ready",s.f());
        CountDownLatch inserted=new CountDownLatch(1),release=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        doAnswer(inv->{
            Notification result=(Notification)inv.callRealMethod();
            NoticeService.NotificationCommand command=inv.getArgument(0);
            if("ACTIVITY_ADMISSION".equals(command.notificationTypeCode()) && command.sourceEventKey().startsWith("ADMISSION:"+app+":")) {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                inserted.countDown(); assertTrue(release.await(20,TimeUnit.SECONDS));
            }
            return result;
        }).when(delivery).create(any());
        try {
            var decided=pool.submit(()->invoke(s.host(),"decide",s.f(),app,actor(s,"reviewerA"),"ALLOW",200));
            assertTrue(inserted.await(15,TimeUnit.SECONDS));
            var revoked=pool.submit(()->raw(s,memberPath(s,member(s)),actor(s,"adminA"),revokeBody(0),key()));
            try { awaitLock("business_role"); } finally { release.countDown(); }
            assertEquals(200,revoked.get(20,TimeUnit.SECONDS).statusCode()); decided.get(20,TimeUnit.SECONDS);
            String ref=assertCurrentAdmissionOwner(s,app);
            assertNoticeAccess(s,ref);
            System.out.println("T165_CONCURRENCY notification-first realMysqlWait=true table=business_role");
        } finally { release.countDown(); pool.shutdownNow(); reset(delivery); }
    }

    @Test void reviewRevocationFirstSerializesWithDelayedCreation() throws Exception {
        Scene s=unstartedScene(); String app=invoke(s.host(),"ready",s.f()); String member=member(s);
        CountDownLatch waiting=new CountDownLatch(1),release=new CountDownLatch(1);
        var pool=Executors.newSingleThreadExecutor();
        doAnswer(inv->{
            NoticeService.NotificationCommand command=inv.getArgument(0);
            if("ACTIVITY_ADMISSION".equals(command.notificationTypeCode()) && command.sourceEventKey().startsWith("ADMISSION:"+app+":")) {
                waiting.countDown(); assertTrue(release.await(20,TimeUnit.SECONDS));
            }
            return inv.callRealMethod();
        }).when(notice).createPostCommitNotification(any());
        try {
            var decided=pool.submit(()->invoke(s.host(),"decide",s.f(),app,actor(s,"reviewerA"),"ALLOW",200));
            assertTrue(waiting.await(15,TimeUnit.SECONDS));
            heldRace(()->members.revoke(principal(actor(s,"adminA")),str(s.f(),"orgA"),member,new RevokeRequest(0L,"撤权先行"),key()),
                    ()->{release.countDown(); return decided.get(20,TimeUnit.SECONDS);},"business_role");
            assertCurrentAdmissionOwner(s,app);
            System.out.println("T165_CONCURRENCY revocation-first realMysqlWait=true table=business_role");
        } finally { release.countDown(); pool.shutdownNow(); reset(notice); }
    }

    private String assertCurrentAdmissionOwner(Scene s,String app) {
        var row=db.queryForMap("SELECT notification_ref,owner_account_id,recipient_account_id,organizer_id,market_id,followup_status_code FROM notification WHERE notification_type_code='ACTIVITY_ADMISSION' AND action_path=? ORDER BY notification_id DESC LIMIT 1","/activity-applications/"+app);
        assertEquals(num(actor(s,"adminA"),"id"),((Number)row.get("owner_account_id")).longValue());
        assertEquals(num(actor(s,"merchant"),"id"),((Number)row.get("recipient_account_id")).longValue());
        assertEquals("PENDING",row.get("followup_status_code")); assertNull(row.get("organizer_id")); assertNull(row.get("market_id"));
        return row.get("notification_ref").toString();
    }

    @Test void reviewSlowMailDoesNotHoldPermissionLockAndPendingRechecksRevokedScope() throws Exception {
        Scene s=unstartedScene(); String app=invoke(s.host(),"ready",s.f());
        CountDownLatch sending=new CountDownLatch(1),release=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        doAnswer(inv->{
            EmailChannelClient.EmailMessage message=inv.getArgument(0);
            if(count("SELECT COUNT(*) FROM notification WHERE notification_ref=? AND notification_type_code='ACTIVITY_ADMISSION' AND action_path=?",message.notificationRef(),"/activity-applications/"+app)>0) {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                sending.countDown(); assertTrue(release.await(20,TimeUnit.SECONDS));
            }
            return inv.callRealMethod();
        }).when(email).send(any());
        try {
            var decided=pool.submit(()->invoke(s.host(),"decide",s.f(),app,actor(s,"reviewerA"),"ALLOW",200));
            assertTrue(sending.await(15,TimeUnit.SECONDS));
            String auth=authorization(s,"APPLICATION_REVIEW_ASSIST");
            var revoked=pool.submit(()->raw(s,"/markets/"+market(s)+"/authorizations/"+auth+"/revoke",actor(s,"adminA"),revokeBody(0),key()));
            assertEquals(200,revoked.get(8,TimeUnit.SECONDS).statusCode());
            assertEquals(1,count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1",member(s)));
            release.countDown(); decided.get(20,TimeUnit.SECONDS);
            assertNoticeAccess(s,assertCurrentAdmissionOwner(s,app));
            System.out.println("T165_CONCURRENCY smtp-outside-transaction=true revokeCompletedWhileSmtpBlocked=true pendingOwnerRechecked=true");
        } finally { release.countDown(); pool.shutdownNow(); reset(email); }
    }

    @Test void reviewOtherMarketAndOrganizationAndLegitimateOwnersArePreserved() throws Exception {
        Scene s=scene(true); String otherMarket=str(s.f(),"marketA2");
        JsonNode submitted=invoke(s.host(),"submit",s.f(),otherMarket,List.of()); String app=submitted.path("applicationRef").asText();
        invoke(s.host(),"review",s.f(),app,"MATCH","MATCH","MATCH",actor(s,"reviewerA"),200);
        invoke(s.host(),"decide",s.f(),app,actor(s,"reviewerA"),"ALLOW",200);
        Scene other=scene(true); String otherApp=str(other.raw(),"app");
        var otherBefore=db.queryForList("SELECT notification_ref,owner_account_id,recipient_account_id,version FROM notification WHERE action_path IN (?,?) ORDER BY notification_ref","/activity-applications/"+app,"/activity-applications/"+otherApp);
        String auth=authorization(s,"APPLICATION_REVIEW_ASSIST");
        assertEquals(200,raw(s,"/markets/"+market(s)+"/authorizations/"+auth+"/revoke",actor(s,"adminA"),revokeBody(0),key()).statusCode());
        assertEquals(otherBefore,db.queryForList("SELECT notification_ref,owner_account_id,recipient_account_id,version FROM notification WHERE action_path IN (?,?) ORDER BY notification_ref","/activity-applications/"+app,"/activity-applications/"+otherApp));
        assertTrue(count("SELECT COUNT(*) FROM notification WHERE action_path=? AND notification_type_code='TODO_REVIEW_REMINDER' AND owner_account_id=?","/activity-applications/"+str(s.raw(),"app"),num(actor(s,"merchant"),"id"))>0);
        for(String owner:List.of("platformAdmin","platformReviewer","merchant")) {
            String source="T165_SHARED:"+key(); long account=num(actor(s,owner),"id");
            notices.createPostCommitNotification(new NoticeService.NotificationCommand(num(actor(s,"merchant"),"id"),null,null,source,
                    "MERCHANT_CERTIFICATION","平台认证既有责任","合法责任保留",account));
            assertEquals(account,db.queryForObject("SELECT owner_account_id FROM notification WHERE source_event_key=?",Long.class,source));
        }
    }

    @Test void reviewSuccessfulReplayStillRequiresCurrentCallerAuthority() throws Exception {
        Scene s=scene(false); String path="/markets/"+market(s)+"/authorizations/"+authorization(s,"APPLICATION_REVIEW_ASSIST")+"/revoke",requestKey=key();
        assertEquals(200,raw(s,path,actor(s,"adminA"),revokeBody(0),requestKey).statusCode());
        // 仅测试前置：为组织提供第二位有效管理员，使正式撤权可交接而非缺位拒绝。
        db.update("UPDATE organizer_member SET is_current=0,revoked_at=UTC_TIMESTAMP(6) WHERE account_id=? AND is_current=1",num(actor(s,"adminB"),"id"));
        db.update("INSERT INTO organizer_member(member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES(?,?,?,UTC_TIMESTAMP(6),1,0,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))","mem_"+key(),org(s),num(actor(s,"adminB"),"id"),num(actor(s,"platformAdmin"),"id"));
        assertEquals(200,raw(s,"/test/account-access",actor(s,"platformAdmin"),Map.of("accountRef",str(actor(s,"adminA"),"ref"),"roleCode","ORGANIZER_ADMIN","action","REVOKE"),key()).statusCode());
        long audit=count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?",org(s));
        assertEquals(401,raw(s,path,actor(s,"adminA"),revokeBody(0),requestKey).statusCode());
        assertEquals(audit,count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?",org(s)));
    }
}
