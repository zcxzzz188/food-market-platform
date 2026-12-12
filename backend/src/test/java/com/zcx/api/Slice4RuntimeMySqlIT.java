package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.Sha256;
import com.zcx.security.JwtService;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.zcx.common.exception.ApiExceptions;

/** Slice 4 真实 TCP / 现有 MySQL / MinIO；仅自有虚构前置与异常注入，不清表。 */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("it")
class Slice4RuntimeMySqlIT extends com.zcx.support.IsolatedTestDatabaseGuard {
    private static final KeyPair KEYS=keys();
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean RequiredAuditService audit;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean com.zcx.service.notice.TodoService todo;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean com.zcx.service.notice.NoticeService notice;
    @Autowired com.zcx.service.file.CertificationFileService files;
    @LocalServerPort int port;
    private final HttpClient http=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @DynamicPropertySource
    static void security(DynamicPropertyRegistry p) {
        p.add("security.jwt.enabled",()->true); p.add("security.jwt.issuer",()->"slice4-it");
        p.add("security.jwt.audience",()->"slice4-it"); p.add("security.jwt.key-id",()->"slice4-it-key");
        p.add("security.jwt.private-key",()->pem("PRIVATE KEY",KEYS.getPrivate().getEncoded()));
        p.add("security.jwt.public-key",()->pem("PUBLIC KEY",KEYS.getPublic().getEncoded()));
        p.add("security.jwt.csrf-secret",()->"slice4-it-csrf-secret-20261202-abcdefghijklmnopqrstuvwxyz");
    }


    @Test
    void fullRectificationLoopRetainsMissingEvidenceAndOriginalInspection() throws Exception {
        Scene s=scene(); Fixture f=s.f(); String site=s.site();
        attend(f.reviewerA(),site,"NORMAL");
        JsonNode inspection=inspect(f.reviewerA(),site,"ABNORMAL");
        policy(f);
        JsonNode issue=issue(f,site,inspection.path("inspectionRef").asText(),true);
        String rect=issue.path("rectificationRef").asText();
        JsonNode submitted=caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T116 已整改但尚未取得必要证据","fileRefs",List.of()));
        assertEquals("WAITING_RECHECK",submitted.path("stateCode").asText());
        assertFalse(submitted.path("evidenceComplete").asBoolean());
        JsonNode missing=caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","须保留缺证据的提交事实"));
        assertEquals("WAITING_RECHECK",missing.path("stateCode").asText());
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_fact WHERE fact_ref=?",submitted.path("latestSubmissionRef").asText()));
        byte[] bytes=sample("T112_BUSINESS_SAMPLE","f100670a4771d25dfef62fa847dddad0c8d802df47be085e74494b1d5dd92392");
        String file=upload(f.merchant(),bytes,"ONSITE_EVIDENCE");
        submitted=caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T116 追加虚构证据，仅作上传下载验证","fileRefs",List.of(file)));
        String fact=submitted.path("latestSubmissionRef").asText();
        HttpResponse<byte[]> download=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/onsite-participations/"+site+"/facts/"+fact+"/files/"+file))
                .header("Authorization","Bearer "+jwt.issueAccess(f.merchant().ref(),f.merchant().family(),Instant.now()).value()).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200,download.statusCode()); assertEquals("no-store",download.headers().firstValue("Cache-Control").orElse(null)); assertArrayEquals(bytes,download.body());
        assertEquals("CONTINUE_RECTIFICATION",caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CONTINUE_RECTIFICATION","reasonSummary","人工复查仍有需要整改的内容")).path("stateCode").asText());
        String second=upload(f.merchant(),sample("T112_FOOD_SAMPLE","d3359d806d3b59e897e694884c4d1a08b35cd11ca7f9c9c50ecc8c50abfdd6dc"),"ONSITE_EVIDENCE");
        caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T116 追加第二轮整改及不同虚构样例证据","fileRefs",List.of(second)));
        JsonNode closed=caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","有权现场人员人工复查通过，不倒改原巡查"));
        assertEquals("CLOSED",closed.path("stateCode").asText());
        assertEquals("ABNORMAL",scalar("SELECT outcome_code FROM onsite_inspection WHERE inspection_ref=?",String.class,inspection.path("inspectionRef").asText()));
        assertEquals(3,count("SELECT COUNT(*) FROM onsite_fact WHERE rectification_id=(SELECT rectification_id FROM onsite_rectification WHERE rectification_ref=?) AND type_code='MERCHANT_RECTIFICATION_SUBMITTED'",rect));
        assertEquals(2,count("SELECT COUNT(*) FROM onsite_evidence_link l JOIN onsite_fact f ON f.fact_id=l.fact_id JOIN onsite_rectification r ON r.rectification_id=f.rectification_id WHERE r.rectification_ref=?",rect));
        call("POST","/rectifications/"+rect+"/reviews",f.merchant(),Map.of("expectedVersion",closed.path("version").asLong(),"conclusionCode","CLOSE","reasonSummary","商户不得自行关闭"),403);
        System.out.println("T116_TCP rectificationLoop=true missingEvidenceRetained=true immutableInspection=true site="+site+" rectification="+rect);
    }

    @Test
    void allocationRequiresCurrentAllowAndIsUniqueInBothDirections() throws Exception {
        Fixture f=fixture(false); String booth=booth(f);
        JsonNode submitted=submit(f,f.marketA(),List.of()); String ref=submitted.path("applicationRef").asText();
        call("POST","/activity-applications/"+ref+"/booth-allocations",f.reviewerA(),allocation(0,booth),422);
        assertEquals(0,count("SELECT COUNT(*) FROM onsite_participation WHERE application_id=(SELECT application_id FROM activity_application WHERE application_ref=?)",ref));
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,ref,f.reviewerA(),"ALLOW",200);
        String idem=key(); HttpResponse<String> first=raw("POST","/activity-applications/"+ref+"/booth-allocations",f.reviewerA(),allocation(0,booth),idem);
        assertEquals(200,first.statusCode()); String site=json.readTree(first.body()).path("data").path("onsiteRef").asText();
        HttpResponse<String> replay=raw("POST","/activity-applications/"+ref+"/booth-allocations",f.reviewerA(),allocation(0,booth),idem);
        assertEquals(200,replay.statusCode()); assertEquals("true",replay.headers().firstValue("Idempotency-Replayed").orElse(null));
        call("POST","/activity-applications/"+ref+"/booth-allocations",f.reviewerA(),allocation(1,booth),422);
        Fixture other=fixture(false); String otherRef=submit(other,f.marketA(),List.of()).path("applicationRef").asText();
        JsonNode secondApp=call("GET","/activity-applications/"+otherRef,f.reviewerA(),null,200);
        secondApp=call("POST","/activity-applications/"+otherRef+"/reviews",f.reviewerA(),reviewBody(secondApp.path("version").asLong(),"MATCH","MATCH","MATCH"),200);
        call("POST","/activity-applications/"+otherRef+"/decisions",f.reviewerA(),Map.of("expectedVersion",secondApp.path("version").asLong(),"conclusionCode","ALLOW","reasonSummary","T116 第二商户由本场指定责任人作出决定"),200);
        call("POST","/activity-applications/"+otherRef+"/booth-allocations",f.reviewerA(),allocation(0,booth),409);
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_allocation WHERE booth_id=(SELECT booth_id FROM onsite_booth WHERE booth_ref=?) AND current_marker=1",booth));
        String next=booth(f);
        siteCommand(f.reviewerA(),site,"booth-adjustments",Map.of("boothRef",next,"reasonSummary","T116 合法调整，不覆盖旧分配"));
        assertEquals(2,count("SELECT COUNT(*) FROM onsite_allocation WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",site));
        siteCommand(f.reviewerA(),site,"booth-releases",Map.of("reasonSummary","T116 主办方显式释放"));
        assertEquals(0,count("SELECT COUNT(*) FROM onsite_allocation WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?) AND current_marker=1",site));
        System.out.println("T116_TCP noReservationBeforeAllow=true bidirectionalUnique=true adjustmentHistory=true");
    }

    @Test
    void concurrentAllocationHasOneWinnerAndNoOrphanFacts() throws Exception {
        Fixture f=fixture(false); String app=allowedApplication(f), booth=booth(f);
        java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->raw("POST","/activity-applications/"+app+"/booth-allocations",f.reviewerA(),allocation(0,booth),key()).statusCode());
            var b=pool.submit(()->raw("POST","/activity-applications/"+app+"/booth-allocations",f.reviewerA(),allocation(0,booth),key()).statusCode());
            List<Integer> statuses=new ArrayList<>(List.of(a.get(),b.get())); statuses.sort(Integer::compareTo); assertEquals(List.of(200,409),statuses);
        } finally { pool.shutdown(); }
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_allocation WHERE booth_id=(SELECT booth_id FROM onsite_booth WHERE booth_ref=?) AND current_marker=1",booth));
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_fact WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE application_id=(SELECT application_id FROM activity_application WHERE application_ref=?)) AND type_code='BOOTH_ALLOCATED'",app));
    }

    @Test
    void missingAttendanceRequiresAdministratorAndNeverDirectlyAllowsOperations() throws Exception {
        Scene s=scene(); Fixture f=s.f(); String site=s.site();
        JsonNode pending=attend(f.reviewerA(),site,"MANUAL_MISSING");
        assertEquals("MANUAL_PENDING",pending.path("attendanceStatus").asText()); assertFalse(pending.path("attended").asBoolean());
        call("POST","/onsite-participations/"+site+"/attendance-confirmations",f.reviewerA(),Map.of("expectedVersion",pending.path("version").asLong(),"conclusionCode","CONFIRM","reasonSummary","工作人员不能代管理员确认补记"),403);
        JsonNode confirmed=siteCommand(f.adminA(),site,"attendance-confirmations",Map.of("conclusionCode","CONFIRM","reasonSummary","主办方管理员核对原到场依据并确认补记"));
        assertEquals("MANUAL_CONFIRMED",confirmed.path("attendanceStatus").asText()); assertTrue(confirmed.path("attended").asBoolean());
        assertEquals(2,count("SELECT COUNT(*) FROM onsite_fact WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?) AND type_code IN ('ATTENDANCE_RECORDED','ATTENDANCE_CONFIRMED')",site));
        System.out.println("T116_TCP manualAttendanceRequiresAdmin=true site="+site);
    }

    @Test
    void offlineArrivalIsOnlyAnUnverifiedFactAndRechecksQualificationBeforeConfirmation() throws Exception {
        Scene s=scene(); Fixture f=s.f(); certification(f,false,false);
        JsonNode pending=attend(f.reviewerA(),s.site(),"OFFLINE_PENDING");
        assertEquals("OFFLINE_PENDING",pending.path("attendanceStatus").asText()); assertFalse(pending.path("attended").asBoolean());
        call("POST","/onsite-participations/"+s.site()+"/attendance-confirmations",f.reviewerA(),Map.of("expectedVersion",pending.path("version").asLong(),"conclusionCode","CONFIRM","reasonSummary","恢复服务后必须重查资格"),422);
        JsonNode current=siteGet(f.reviewerA(),s.site()); assertFalse(current.path("attended").asBoolean()); assertTrue(current.path("qualificationBlocked").asBoolean());
        call("POST","/onsite-participations/"+s.site()+"/inspections",f.reviewerA(),inspectionBody(current.path("version").asLong(),"NORMAL"),422);
    }

    @Test
    void certificationLossStopsUnexecutedStepsButKeepsAllocationAndAlreadyObservedFacts() throws Exception {
        Fixture before=fixture(false); String app=allowedApplication(before), booth=booth(before); certification(before,true,false);
        call("POST","/activity-applications/"+app+"/booth-allocations",before.reviewerA(),allocation(0,booth),422);
        Scene allocated=scene(); Fixture f=allocated.f(); String site=allocated.site();
        String allocation=siteGet(f.reviewerA(),site).path("currentAllocation").path("allocationRef").asText();
        certification(f,false,false);
        call("POST","/onsite-participations/"+site+"/attendance",f.reviewerA(),attendanceBody(1,"NORMAL"),422);
        JsonNode paused=siteGet(f.reviewerA(),site); assertEquals("PAUSED_QUALIFICATION",paused.path("allocationStatus").asText());
        assertEquals(allocation,paused.path("currentAllocation").path("allocationRef").asText()); assertFalse(paused.path("attended").asBoolean());
        certification(f,false,true); check(f,allocated.app());
        review(f,allocated.app(),"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,allocated.app(),f.reviewerA(),"ALLOW",200);
        siteCommand(f.reviewerA(),site,"eligibility-checks",Map.of("reasonSummary","T116 人工复核和新决定后显式恢复"));
        attend(f.reviewerA(),site,"NORMAL"); certification(f,false,false);
        JsonNode observed=inspect(f.reviewerA(),site,"ABNORMAL"); assertEquals("ABNORMAL",observed.path("outcomeCode").asText());
        JsonNode current=siteGet(f.reviewerA(),site); assertTrue(current.path("attended").asBoolean()); assertTrue(current.path("qualificationBlocked").asBoolean());
        assertEquals("UNDETERMINED",current.path("operatingDisposition").asText());
        siteCommand(f.reviewerA(),site,"dispositions",Map.of("conclusionCode","PAUSE","reasonSummary","主办方依据现场事实人工判断暂停，非系统自动停业"));
        assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/dispositions",
                Map.of("expectedVersion",siteGet(f.reviewerA(),site).path("version").asLong(),"conclusionCode","CONTINUE","reasonSummary","失效资格不得从暂停直接恢复"),422035);
        certification(f,false,true); check(f,allocated.app());
        review(f,allocated.app(),"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,allocated.app(),f.reviewerA(),"ALLOW",200);
        siteCommand(f.reviewerA(),site,"dispositions",Map.of("conclusionCode","CONTINUE","reasonSummary","资格与本场决定恢复后允许继续"));
        assertEquals("APPROVED_VALID",scalar("SELECT current_effect_status_code FROM merchant_certification WHERE cert_kind_code='QUALIFICATION' AND merchant_id=? AND current_marker=1",String.class,f.merchantId()));
        assertTrue(get(f,allocated.app()).path("decisions").size()>=2);
        Scene organizationLoss=scene(); attend(organizationLoss.f().reviewerA(),organizationLoss.site(),"NORMAL");
        organizer(organizationLoss.f(),false); inspect(organizationLoss.f().reviewerA(),organizationLoss.site(),"NORMAL");
        assertEquals("ORGANIZER_INVALID",siteGet(organizationLoss.f().reviewerA(),organizationLoss.site()).path("basisReason").asText());
        assertEquals("UNDETERMINED",siteGet(organizationLoss.f().reviewerA(),organizationLoss.site()).path("operatingDisposition").asText());
        System.out.println("T116_TCP qualificationWindows=true noAutomaticReleaseOrShutdown=true site="+site);
    }

    @Test
    void deadlinesUseNaturalWindowAndRespectAdministratorBoundsAndTenantRoles() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL"); JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL");
        long version=siteGet(f.reviewerA(),s.site()).path("version").asLong();
        call("POST","/inspections/"+inspection.path("inspectionRef").asText()+"/rectifications",f.reviewerA(),Map.of("expectedVersion",version,"requirementSummary","不得超过本场自然窗口","evidenceRequired",true,"dueAt",now().plusDays(3).toString()),422);
        JsonNode r=call("POST","/inspections/"+inspection.path("inspectionRef").asText()+"/rectifications",f.reviewerA(),Map.of("expectedVersion",version,"requirementSummary","未设管理员策略时使用本场自然窗口","evidenceRequired",true,"dueAt",now().plusHours(1).toString()),201);
        String rect=r.path("rectificationRef").asText();
        assertEquals("WAITING_MERCHANT",r.path("stateCode").asText());
        assertEquals("MARKET_END_BOUNDED",scalar("SELECT JSON_UNQUOTE(JSON_EXTRACT(data_json,'$.deadlineBoundarySource')) FROM onsite_fact WHERE rectification_id=(SELECT rectification_id FROM onsite_rectification WHERE rectification_ref=?) AND type_code='RECTIFICATION_REQUIRED'",String.class,rect));
        call("POST","/markets/"+f.marketA()+"/onsite-deadline-policy",f.reviewerA(),Map.of("expectedVersion",0,"deadlineLimitAt",now().plusDays(1).toString(),"reasonSummary","工作人员不能自设管理员边界"),403);
        policy(f);
        call("POST","/rectifications/"+rect+"/deadline-updates",f.reviewerA(),Map.of("expectedVersion",0,"dueAt",now().plusDays(2).toString(),"reasonSummary","不允许越管理员边界"),422);
        call("POST","/rectifications/"+rect+"/reviews",f.merchant(),Map.of("expectedVersion",0,"conclusionCode","CLOSE","reasonSummary","商户不得自行关闭"),403);
        for(Actor actor:List.of(f.adminB(),f.reviewerB(),f.otherMerchant())) {
            call("GET","/onsite-participations/"+s.site(),actor,null,404);
            call("GET","/onsite-participations/"+s.site()+"/history",actor,null,404);
            call("GET","/rectifications/"+rect,actor,null,404);
        }
        for(Actor actor:List.of(f.platformAdmin(),f.platformReviewer())) {
            call("GET","/onsite-participations/"+s.site(),actor,null,403);
            call("POST","/rectifications/"+rect+"/reviews",actor,Map.of("expectedVersion",0,"conclusionCode","CLOSE","reasonSummary","平台和 AI 不得代现场人工结论"),403);
        }
        call("GET","/onsite-participations/"+s.site(),null,null,401);
        JsonNode own=call("GET","/onsite-participations?pageNum=1&pageSize=1",f.merchant(),null,200); assertEquals(1,own.path("records").size());
        call("GET","/onsite-participations/"+s.site()+"/history?page%5Bsize%5D=1",f.reviewerA(),null,400);
        JsonNode history=call("GET","/onsite-participations/"+s.site()+"/history?pageNum=2&pageSize=1",f.reviewerA(),null,200); assertEquals(2,history.path("pageNum").asInt());
    }

    @Test
    void expiryAndNotificationFailureNeverInferMerchantRefusal() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL"); JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL"); policy(f);
        doThrow(new IllegalStateException("T116_NOTIFICATION_FAULT")).when(notice).createPostCommitNotification(argThat(c->c!=null && c.sourceEventKey().startsWith("ONSITE:")));
        JsonNode r=issue(f,s.site(),inspection.path("inspectionRef").asText(),true); String rect=r.path("rectificationRef").asText();
        db.update("UPDATE onsite_rectification SET due_at=? WHERE rectification_ref=?",now().minusMinutes(1),rect);
        JsonNode submitted=caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T116 逾期仍保留真实提交事实","fileRefs",List.of()));
        assertEquals("WAITING_RECHECK",submitted.path("stateCode").asText()); assertTrue(submitted.path("overdue").asBoolean());
        assertTrue(count("SELECT COUNT(*) FROM audit_log WHERE action_code='NOTICE_DELIVERY_FAILED' AND occurred_at>=?",now().minusMinutes(1))>0);
        assertEquals("WAITING_RECHECK",caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","缺证据仍等待复查，不由逾期或通知失败推定拒绝")).path("stateCode").asText());
    }

    @Test
    void requiredAuditAndTodoFailuresRollbackOnlyTheAttemptAndKeepOriginalInspection() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL");
        long before=siteGet(f.reviewerA(),s.site()).path("version").asLong();
        doThrow(ApiExceptions.dependencyUnavailable()).when(audit).record(argThat(e->e!=null && "ONSITE_INSPECTION_RECORDED".equals(e.actionCode())));
        call("POST","/onsite-participations/"+s.site()+"/inspections",f.reviewerA(),inspectionBody(before,"ABNORMAL"),503);
        assertEquals(0,count("SELECT COUNT(*) FROM onsite_inspection WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",s.site()));
        assertEquals(before,siteGet(f.reviewerA(),s.site()).path("version").asLong());
        reset(audit); JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL"); policy(f);
        doThrow(ApiExceptions.requiredTodoUnavailable()).when(todo).createRequired(argThat(c->c!=null && c.sourceEventKey().startsWith("ONSITE:")));
        call("POST","/inspections/"+inspection.path("inspectionRef").asText()+"/rectifications",f.reviewerA(),Map.of("expectedVersion",siteGet(f.reviewerA(),s.site()).path("version").asLong(),"requirementSummary","关键责任待办失败必须回滚本次新整改","evidenceRequired",true,"dueAt",now().plusHours(1).toString()),503);
        assertEquals(0,count("SELECT COUNT(*) FROM onsite_rectification WHERE inspection_id=(SELECT inspection_id FROM onsite_inspection WHERE inspection_ref=?)",inspection.path("inspectionRef").asText()));
        assertEquals("ABNORMAL",scalar("SELECT outcome_code FROM onsite_inspection WHERE inspection_ref=?",String.class,inspection.path("inspectionRef").asText()));
    }

    @Test
    void onsiteEvidenceCannotBindBackToPlatformOrBeReadAcrossTenantsAndThreeAxesRemainSeparate() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL");
        byte[] bytes=sample("T112_BUSINESS_SAMPLE","f100670a4771d25dfef62fa847dddad0c8d802df47be085e74494b1d5dd92392");
        String file=upload(f.reviewerA(),bytes,"ONSITE_EVIDENCE");
        JsonNode inspection=siteCommand(f.reviewerA(),s.site(),"inspections",Map.of("outcomeCode","ABNORMAL","factsSummary","T116 工作人员新上传本场虚构巡查证据","occurredAt",now().minusSeconds(1).toString(),"fileRefs",List.of(file)));
        String path="/onsite-participations/"+s.site()+"/facts/"+inspection.path("factRef").asText()+"/files/"+file;
        call("GET",path,f.adminB(),null,404); call("GET",path,f.otherMerchant(),null,404); call("GET",path,null,null,401);
        JsonNode market=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        assertEquals("STARTED",market.path("lifecycleStatus").asText()); assertEquals("STOPPED",market.path("applicationStatus").asText()); assertEquals("UNPUBLISHED",market.path("publicStatus").asText());
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_evidence_link l JOIN file_metadata m ON m.file_metadata_id=l.file_metadata_id WHERE m.object_ref=?",file));
        policy(f); JsonNode issue=issue(f,s.site(),inspection.path("inspectionRef").asText(),true);
        String merchantEvidence=upload(f.merchant(),bytes,"ONSITE_EVIDENCE");
        caseCommand(f.merchant(),issue.path("rectificationRef").asText(),"submissions",Map.of("explanation","T116 商户本人本场整改证据","fileRefs",List.of(merchantEvidence)));
        String materialRef=ref("mat"); long subject=id("SELECT certification_id FROM merchant_certification WHERE cert_kind_code='SUBJECT' AND merchant_id=? AND current_marker=1",f.merchantId());
        db.update("INSERT INTO merchant_certification_material(material_ref,certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,created_at,updated_at,version) VALUES(?,?,'MAT-FS-001',1,'REQUIRED','ACCEPTED',?,?,?,?,0)",materialRef,subject,f.merchant().id(),now(),now(),now());
        long material=id("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?",materialRef);
        assertThrows(com.zcx.common.exception.BusinessException.class,()->files.bindExistingFiles(material,f.merchant().id(),List.of(merchantEvidence)));
        assertEquals(0,count("SELECT COUNT(*) FROM merchant_certification_material_file_link l JOIN file_metadata m ON m.file_metadata_id=l.file_metadata_id WHERE m.object_ref=?",merchantEvidence));
    }

    @Test
    void onsiteAuthorizationIsIndependentOfAdmissionResponsibilityAndRevocationImmediatelyDenies() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL");
        db.update("UPDATE market_authorization SET is_current=0,revoked_at=? WHERE market_id=? AND authorization_scope_code='APPLICATION_REVIEW_ASSIST'",now(),f.marketAId());
        db.update("UPDATE activity_reviewer_assignment SET is_current=0,ended_at=? WHERE market_id=?",now(),f.marketAId());
        inspect(f.reviewerA(),s.site(),"NORMAL");
        db.update("UPDATE market_authorization SET expires_at=? WHERE market_id=? AND authorization_scope_code='ONSITE_OPERATION_ASSIST'",now().minusSeconds(1),f.marketAId());
        call("GET","/onsite-participations/"+s.site(),f.reviewerA(),null,404);
        call("POST","/onsite-participations/"+s.site()+"/inspections",f.reviewerA(),inspectionBody(3,"NORMAL"),404);
        call("GET","/onsite-participations/"+s.site(),f.adminA(),null,200);
    }

    @Test
    void noShowIsNotInferredEarlyAndLateArrivalNeedsExplicitHumanConfirmation() throws Exception {
        Scene s=scene(); Fixture f=s.f();
        call("POST","/onsite-participations/"+s.site()+"/attendance",f.reviewerA(),attendanceBody(1,"NO_SHOW"),422);
        JsonNode late=attend(f.reviewerA(),s.site(),"LATE_PENDING"); assertFalse(late.path("attended").asBoolean());
        JsonNode confirmed=siteCommand(f.reviewerA(),s.site(),"attendance-confirmations",Map.of("conclusionCode","CONFIRM","reasonSummary","T116 授权人员人工核对迟到待判事实后确认，不自动认定未到场"));
        assertEquals("CHECKED_IN",confirmed.path("attendanceStatus").asText()); assertTrue(confirmed.path("attended").asBoolean());
    }

    @Test
    void sameMerchantCannotReserveTwoBoothsEvenAcrossHistoricalApplications() throws Exception {
        Fixture f=fixture(false); String first=allowedApplication(f), booth=booth(f);
        call("POST","/activity-applications/"+first+"/booth-allocations",f.reviewerA(),allocation(0,booth),200);
        // 仅本用例自有历史前置；验证数据库约束不依赖申请当前标记。
        db.update("UPDATE activity_application SET current_marker=0 WHERE application_ref=?",first);
        String second=allowedApplication(f), secondBooth=booth(f);
        call("POST","/activity-applications/"+second+"/booth-allocations",f.reviewerA(),allocation(0,secondBooth),409);
        assertEquals(1,count("SELECT COUNT(*) FROM onsite_allocation WHERE market_id=? AND merchant_id=? AND current_marker=1",f.marketAId(),f.merchantId()));
        assertEquals(0,count("SELECT COUNT(*) FROM onsite_participation WHERE application_id=(SELECT application_id FROM activity_application WHERE application_ref=?)",second));
    }

    @Test
    void factEndMakesPhysicalAllocationReadOnlyAndDoesNotRewriteSubsequentRectificationHistory() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL"); JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL"); policy(f);
        String rect=issue(f,s.site(),inspection.path("inspectionRef").asText(),false).path("rectificationRef").asText();
        JsonNode market=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        call("POST","/markets/"+f.marketA()+"/fact-end",f.adminA(),Map.of("expectedVersion",market.path("marketVersion").asLong(),"reason","T116 只形成事实结束，不实施 Slice 5 归档"),200);
        JsonNode site=siteGet(f.reviewerA(),s.site()); assertEquals("ENDED_READ_ONLY",site.path("allocationStatus").asText()); assertFalse(site.path("currentAllocation").isNull());
        call("POST","/onsite-participations/"+s.site()+"/booth-releases",f.reviewerA(),Map.of("expectedVersion",site.path("version").asLong(),"reasonSummary","结束后不能改写原摊位事实"),422);
        caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T116 结束后仍追加既有异常的解决事实","fileRefs",List.of()));
        assertEquals("CLOSED",caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","追加人工复查结论，不倒改原异常巡查或归档")).path("stateCode").asText());
        assertEquals("ABNORMAL",scalar("SELECT outcome_code FROM onsite_inspection WHERE inspection_ref=?",String.class,inspection.path("inspectionRef").asText()));
    }

    @Test
    void stateMachineRejectsTerminalPolicyChecksAndPreOpeningFieldOperations() throws Exception {
        Scene s=scene(); Fixture f=s.f(); String site=s.site();
        long v=siteGet(f.reviewerA(),site).path("version").asLong();
        for(String state:List.of("FACT_ENDED","TERMINATED","CANCELED")) {
            db.update("UPDATE food_market SET lifecycle_status=? WHERE market_id=?",state,f.marketAId());
            assertOnsiteBlocked(f.adminA(),site,"/markets/"+f.marketA()+"/onsite-deadline-policy",
                    Map.of("expectedVersion",0,"deadlineLimitAt",now().plusHours(3).toString(),"reasonSummary","终态冻结策略"),422035);
            assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/eligibility-checks",
                    Map.of("expectedVersion",v,"reasonSummary","终态不得重写现场"),422035);
        }
        for(String state:List.of("CREATED_NOT_OPEN","WAITING_TO_START")) {
            db.update("UPDATE food_market SET lifecycle_status=? WHERE market_id=?",state,f.marketAId());
            assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/attendance",attendanceBody(v,"NORMAL"),422035);
            db.update("UPDATE onsite_participation SET attended=1,attendance_status='CHECKED_IN' WHERE onsite_ref=?",site);
            assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/inspections",inspectionBody(v,"NORMAL"),422035);
            assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/dispositions",
                    Map.of("expectedVersion",v,"conclusionCode","CONTINUE","reasonSummary","未开市不得现场处置"),422035);
            db.update("UPDATE onsite_participation SET attended=0,attendance_status='MANUAL_PENDING' WHERE onsite_ref=?",site);
            assertOnsiteBlocked(f.adminA(),site,"/onsite-participations/"+site+"/attendance-confirmations",
                    Map.of("expectedVersion",v,"conclusionCode","CONFIRM","reasonSummary","未开市不得确认到场"),422035);
            db.update("UPDATE onsite_participation SET attendance_status='NOT_CHECKED' WHERE onsite_ref=?",site);
        }
        db.update("UPDATE food_market SET lifecycle_status='STARTED' WHERE market_id=?",f.marketAId());
        db.update("UPDATE onsite_participation SET attendance_status='PAUSED_QUALIFICATION' WHERE onsite_ref=?",site);
        for(String kind:List.of("MANUAL_MISSING","OFFLINE_PENDING")) {
            assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/attendance",attendanceBody(v,kind),422035);
        }
        siteCommand(f.reviewerA(),site,"eligibility-checks",Map.of("reasonSummary","重检恢复资格"));
        attend(f.reviewerA(),site,"NORMAL");
        assertOnsiteBlocked(f.reviewerA(),site,"/onsite-participations/"+site+"/booth-releases",
                Map.of("expectedVersion",siteGet(f.reviewerA(),site).path("version").asLong(),"reasonSummary","到场后不得释放"),422035);
        inspect(f.reviewerA(),site,"NORMAL");
    }

    @Test
    void waitingRecheckCannotBeOverwrittenUntilReviewRequestsAnotherSubmission() throws Exception {
        Scene s=scene(); Fixture f=s.f(); String site=s.site(); attend(f.reviewerA(),site,"NORMAL");
        String inspection=inspect(f.reviewerA(),site,"ABNORMAL").path("inspectionRef").asText();
        String rect=issue(f,site,inspection,false).path("rectificationRef").asText();
        JsonNode submitted=caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","已提交等待复查","fileRefs",List.of()));
        assertOnsiteBlocked(f.merchant(),site,"/rectifications/"+rect+"/submissions",
                Map.of("expectedVersion",submitted.path("version").asLong(),"explanation","不得覆盖待复查提交","fileRefs",List.of()),422037);
        caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CONTINUE_RECTIFICATION","reasonSummary","明确要求继续整改"));
        caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","合法下一轮整改","fileRefs",List.of()));
        caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","复查关闭"));
    }

    private Map<String,Object> onsiteSnapshot(String site) {
        return Map.of("site",db.queryForMap("SELECT version,allocation_status,attendance_status,attended,operating_disposition,qualification_blocked,basis_reason FROM onsite_participation WHERE onsite_ref=?",site),
                "cases",db.queryForList("SELECT rectification_ref,state_code,version,latest_submission_ref,latest_review_ref,due_at,evidence_complete FROM onsite_rectification WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?) ORDER BY rectification_id",site),
                "policy",db.queryForList("SELECT deadline_limit_at,version FROM onsite_deadline_policy WHERE market_id=(SELECT market_id FROM onsite_participation WHERE onsite_ref=?)",site),
                "facts",count("SELECT COUNT(*) FROM onsite_fact WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",site),
                "audit",count("SELECT COUNT(*) FROM audit_log WHERE market_id=(SELECT market_id FROM onsite_participation WHERE onsite_ref=?)",site));
    }
    private void assertOnsiteBlocked(Actor actor,String site,String path,Object body,int code) throws Exception {
        Map<String,Object> before=onsiteSnapshot(site);
        HttpResponse<String> response=raw("POST",path,actor,body,key());
        assertEquals(422,response.statusCode(),response.body()); assertEquals(code,json.readTree(response.body()).path("code").asInt());
        assertEquals(before,onsiteSnapshot(site));
    }

    private Scene scene() throws Exception {
        Fixture f=fixture(false); String app=allowedApplication(f), booth=booth(f);
        JsonNode onsite=call("POST","/activity-applications/"+app+"/booth-allocations",f.reviewerA(),allocation(0,booth),200);
        JsonNode market=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        for(String step:List.of("application-stop","ready-to-start","start")) {
            market=call("POST","/markets/"+f.marketA()+"/"+step,f.adminA(),Map.of("expectedVersion",market.path("marketVersion").asLong(),"reason","T116 虚构活动现场验证"),200);
        }
        assertFalse(onsite.path("currentAllocation").isNull()); return new Scene(f,app,onsite.path("onsiteRef").asText());
    }
    private record Scene(Fixture f,String app,String site) { }
    private String allowedApplication(Fixture f) throws Exception { String ref=ready(f); decide(f,ref,f.reviewerA(),"ALLOW",200); return ref; }
    private String booth(Fixture f) throws Exception { return call("POST","/markets/"+f.marketA()+"/booths",f.adminA(),Map.of("code","T116-"+key().substring(0,8),"label","T116 虚构摊位"),201).path("boothRef").asText(); }
    private Map<String,Object> allocation(long v,String booth) { return Map.of("expectedVersion",v,"boothRef",booth,"reasonSummary","T116 获准后分配，严禁先占位"); }
    private JsonNode siteGet(Actor actor,String site) throws Exception { return call("GET","/onsite-participations/"+site,actor,null,200); }
    private JsonNode siteCommand(Actor actor,String site,String command,Map<String,Object> extra) throws Exception { Map<String,Object> body=new HashMap<>(extra); body.put("expectedVersion",siteGet(actor,site).path("version").asLong()); return call("POST","/onsite-participations/"+site+"/"+command,actor,body,command.equals("inspections")?201:200); }
    private JsonNode caseCommand(Actor actor,String ref,String command,Map<String,Object> extra) throws Exception { Map<String,Object> body=new HashMap<>(extra); body.put("expectedVersion",call("GET","/rectifications/"+ref,actor,null,200).path("version").asLong()); return call("POST","/rectifications/"+ref+"/"+command,actor,body,200); }
    private Map<String,Object> attendanceBody(long v,String kind) { return Map.of("expectedVersion",v,"kindCode",kind,"occurredAt",now().minusSeconds(1).toString(),"basisSummary","T116 依据主办方最近名单记录虚构到场事实，待核对事实不放行经营"); }
    private JsonNode attend(Actor actor,String site,String kind) throws Exception { return call("POST","/onsite-participations/"+site+"/attendance",actor,attendanceBody(siteGet(actor,site).path("version").asLong(),kind),200); }
    private Map<String,Object> inspectionBody(long v,String outcome) { return Map.of("expectedVersion",v,"outcomeCode",outcome,"factsSummary","T116 虚构现场客观事实，不作法律定性","occurredAt",now().minusSeconds(1).toString(),"fileRefs",List.of()); }
    private JsonNode inspect(Actor actor,String site,String outcome) throws Exception { return call("POST","/onsite-participations/"+site+"/inspections",actor,inspectionBody(siteGet(actor,site).path("version").asLong(),outcome),201); }
    private void policy(Fixture f) throws Exception { call("POST","/markets/"+f.marketA()+"/onsite-deadline-policy",f.adminA(),Map.of("expectedVersion",0,"deadlineLimitAt",now().plusDays(1).toString(),"reasonSummary","T116 管理员明确本场整改最晚处理边界，无统一默认期限"),200); }
    private JsonNode issue(Fixture f,String site,String inspection,boolean evidence) throws Exception { return call("POST","/inspections/"+inspection+"/rectifications",f.reviewerA(),Map.of("expectedVersion",siteGet(f.reviewerA(),site).path("version").asLong(),"requirementSummary","T116 虚构问题整改要求；必要证据缺失不得关闭","evidenceRequired",evidence,"dueAt",now().plusHours(1).toString()),201); }

    private byte[] sample(String variable,String hash) throws Exception {
        String path=System.getenv(variable); assertNotNull(path,"必须提供 T103 虚构样例路径");
        byte[] bytes=Files.readAllBytes(Path.of(path)); assertEquals(hash,Sha256.hex(bytes)); return bytes;
    }
    private String upload(Actor actor,byte[] bytes,String purpose) throws Exception {
        JsonNode intent=call("POST","/files/upload-intents",actor,Map.of("businessPurposeCode",purpose,"objectMime","image/png","objectSizeBytes",bytes.length,"objectSha256",Sha256.hex(bytes)),201);
        String fileRef=intent.path("fileRef").asText(); String boundary="t112"+key();
        byte[] begin=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fictional-sample.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] end=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpRequest request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/files/"+fileRef+"/complete"))
                .header("Authorization","Bearer "+jwt.issueAccess(actor.ref(),actor.family(),Instant.now()).value())
                .header("Idempotency-Key",key()).header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(begin),HttpRequest.BodyPublishers.ofByteArray(bytes),HttpRequest.BodyPublishers.ofByteArray(end))).build();
        HttpResponse<String> result=http.send(request,HttpResponse.BodyHandlers.ofString()); assertEquals(200,result.statusCode(),result.body());
        return fileRef;
    }

    private String ready(Fixture f) throws Exception {
        String ref=submit(f,f.marketA(),List.of()).path("applicationRef").asText(); review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200); return ref;
    }
    private JsonNode submit(Fixture f,String market,List<Map<String,Object>> materials) throws Exception {
        String ref=call("POST","/markets/"+market+"/applications",f.merchant(),null,201).path("applicationRef").asText();
        return call("POST",app(ref)+"/submissions",f.merchant(),submission(0,"虚构食品项目",materials),202);
    }
    private Map<String,Object> submission(long version,String projects,List<Map<String,Object>> materials) {
        return Map.of("expectedVersion",version,"projectsSummary",projects,"conditionsAccepted",true,"policyVersion",0,"materials",materials);
    }
    private Map<String,Object> extra(String code,String summary,List<String> files) { return Map.of("materialCode",code,"summary",summary,"fileRefs",files); }
    private Map<String,Object> command(long version) { return Map.of("expectedVersion",version,"reasonSummary","T116 虚构事实人工处理"); }
    private Map<String,Object> reviewBody(long v,String location,String time,String projects) {
        return Map.of("expectedVersion",v,"locationMatch",location,"timeMatch",time,"projectsMatch",projects,"affectedScope","本场地点、时段与拟经营项目","reasonSummary","当前责任人核对虚构活动依据","reliedMaterialCodes",List.of());
    }
    private JsonNode review(Fixture f,String ref,String location,String time,String projects,Actor actor,int status) throws Exception {
        return call("POST",app(ref)+"/reviews",actor,reviewBody(version(f,ref),location,time,projects),status);
    }
    private JsonNode decide(Fixture f,String ref,Actor actor,String conclusion,int status) throws Exception {
        return call("POST",app(ref)+"/decisions",actor,Map.of("expectedVersion",version(f,ref),"conclusionCode",conclusion,"reasonSummary","当场责任人形成虚构参加决定"),status);
    }
    private void check(Fixture f,String ref) throws Exception { call("POST",app(ref)+"/eligibility-checks",f.merchant(),command(version(f,ref)),200); }
    private JsonNode get(Fixture f,String ref) throws Exception { return call("GET",app(ref),f.merchant(),null,200); }
    private long version(Fixture f,String ref) throws Exception { return get(f,ref).path("version").asLong(); }
    private String app(String ref) { return "/activity-applications/"+ref; }
    private JsonNode call(String method,String path,Actor actor,Object body,int status) throws Exception { return callKey(method,path,actor,body,status,key()); }
    private JsonNode callKey(String method,String path,Actor actor,Object body,int status,String key) throws Exception {
        HttpResponse<String> response=raw(method,path,actor,body,key);
        assertEquals(status,response.statusCode(),method+" "+path+" "+response.body());
        return json.readTree(response.body()).path("data");
    }
    private HttpResponse<String> raw(String method,String path,Actor actor,Object body,String key) throws Exception {
        HttpRequest.Builder builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(30));
        if(actor!=null) { builder.header("Authorization","Bearer "+jwt.issueAccess(actor.ref(),actor.family(),Instant.now()).value()); }
        if(key!=null && !method.equals("GET")) { builder.header("Idempotency-Key",key); }
        builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if(body!=null) { builder.header("Content-Type","application/json"); }
        return http.send(builder.build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private Fixture fixture(boolean stall) {
        Actor adminA=actor("ORGANIZER_ADMIN"),adminB=actor("ORGANIZER_ADMIN"),reviewerA=actor("ORGANIZER_STAFF"),reviewerB=actor("ORGANIZER_STAFF"),merchant=actor("FOOD_MERCHANT"),other=actor("FOOD_MERCHANT"),platform=actor("PLATFORM_ADMIN"),certReviewer=actor("PLATFORM_CERT_REVIEWER");
        String orgA=ref("org"),orgB=ref("org"); long orgAId=organization(orgA,adminA),orgBId=organization(orgB,adminB);
        long adminMember=member(orgAId,adminA),reviewerMember=member(orgAId,reviewerA); member(orgBId,adminB); long reviewerBMember=member(orgBId,reviewerB);
        String marketA=ref("mkt"),marketA2=ref("mkt"),marketB=ref("mkt");
        long a=market(marketA,orgAId,adminA),a2=market(marketA2,orgAId,adminA),b=market(marketB,orgBId,adminB);
        authorize(a,orgAId,reviewerMember,adminA); authorize(a2,orgAId,reviewerMember,adminA); authorize(b,orgBId,reviewerBMember,adminB);
        assign(a,orgAId,reviewerMember,adminA); assign(a2,orgAId,reviewerMember,adminA); assign(b,orgBId,reviewerBMember,adminB);
        String merchantRef=ref("mer"); LocalDateTime now=now();
        db.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,registration_completed_at,created_at,updated_at,version) VALUES (?,?,?,?,?,'REGISTRATION_COMPLETED',?,?,?,0)",merchantRef,merchant.id(),stall?"FOOD_STALL":"FIXED_FOOD_MERCHANT","T116 虚构商户",Sha256.hex(key()),now,now,now);
        long id=id("SELECT merchant_id FROM merchant WHERE merchant_ref=?",merchantRef);
        db.update("INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decided_by_account_id,decided_at,effective_at,expires_at,created_at,updated_at,version,cert_kind_code) VALUES(?,?,1,1,'APPROVED_VALID','FIRST','FIRST','CLOSED','APPROVED',?,?,?,?,?,?,0,'SUBJECT')",ref("scert"),id,certReviewer.id(),now,now.minusDays(1),now.plusYears(1),now,now);
        db.update("INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decided_by_account_id,decided_at,effective_at,expires_at,subject_applicability_gate_code,created_at,updated_at,version,cert_kind_code) VALUES(?,?,1,1,'APPROVED_VALID','FIRST','FIRST','CLOSED','APPROVED',?,?,?,?,'CLEAR',?,?,0,'QUALIFICATION')",ref("qcert"),id,certReviewer.id(),now,now.minusDays(1),now.plusYears(1),now,now);
        long qual=id("SELECT certification_id FROM merchant_certification WHERE cert_kind_code='QUALIFICATION' AND merchant_id=?",id);
        if(stall) { summary(qual,merchant,certReviewer,"MAT-VQ-002","VQ_LOCATION_TIME_JURISDICTION_SUMMARY","虚构地点与时段摘要"); summary(qual,merchant,certReviewer,"MAT-VQ-003","VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY","虚构食品项目与有效期摘要"); }
        else { summary(qual,merchant,certReviewer,"MAT-FQ-004","FQ_MINIMUM_QUALIFICATION_SUMMARY","人工确认的虚构最小经营资质摘要"); }
        db.update("INSERT INTO market_authorization (authorization_ref,organizer_id,market_id,organizer_member_id,authorization_scope_code,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) SELECT ?,organizer_id,market_id,organizer_member_id,'ONSITE_OPERATION_ASSIST',effective_at,1,0,granted_by_account_id,created_at,updated_at FROM market_authorization WHERE market_id=? AND organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE account_id=? AND is_current=1) AND authorization_scope_code='APPLICATION_REVIEW_ASSIST'",ref("authz"),a,reviewerA.id());
        return new Fixture(adminA,adminB,reviewerA,reviewerB,merchant,other,platform,certReviewer,orgA,orgAId,adminMember,marketA,marketA2,marketB,a,id);
    }
    private Actor actor(String role) {
        String ref=ref("acct"),family=ref("fam"); LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,'ACTIVE',?,?)",ref,"t116_"+key(),"test-only-not-used-for-login",now,now);
        long id=id("SELECT account_id FROM user_account WHERE account_ref=?",ref);
        db.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) SELECT ?,role_id,?,? FROM business_role WHERE role_code=?",id,now,now,role);
        db.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",ref("jti"),family,Sha256.hex(key()),id,now,now.plusDays(1),now,now);
        return new Actor(id,ref,family);
    }
    private long organization(String ref,Actor actor) {
        LocalDateTime now=now(); db.update("INSERT INTO organizer(organizer_ref,display_name,created_by_account_id,version,created_at,updated_at) VALUES(?,?,?,0,?,?)",ref,"T116 虚构组织",actor.id(),now,now);
        db.update("UPDATE organizer o JOIN (SELECT ? AS organizer_ref,'APPROVED_VALID' AS current_effect_status,? AS current_certification_ref,? AS current_valid_from,? AS current_valid_until,0 AS version,? AS updated_at) seed ON seed.organizer_ref=o.organizer_ref SET o.cert_effect_status=seed.current_effect_status,o.current_certification_ref=seed.current_certification_ref,o.cert_valid_from=seed.current_valid_from,o.cert_valid_until=seed.current_valid_until,o.cert_version=seed.version,o.cert_updated_at=seed.updated_at",ref,ref("cert"),now.minusDays(1),now.plusYears(1),now);
        return id("SELECT organizer_id FROM organizer WHERE organizer_ref=?",ref);
    }
    private long member(long org,Actor actor) {
        String ref=ref("mem"); LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO organizer_member (member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,1,0,?,?,?)",ref,org,actor.id(),now,actor.id(),now,now);
        return id("SELECT organizer_member_id FROM organizer_member WHERE member_ref=?",ref);
    }
    private long market(String ref,long org,Actor admin) {
        LocalDateTime now=now();
        db.update("INSERT INTO food_market (market_ref,organizer_id,display_name,created_by_account_id,version,created_at,updated_at,category_code,region_code,venue_summary,planned_start_at,planned_end_at,lifecycle_status,application_status,public_status,demo_data_flag) VALUES (?,?,?,?,0,?,?,?,?,?,?,?,'CREATED_NOT_OPEN','OPEN','UNPUBLISHED',1)",ref,org,"T116 虚构市集",admin.id(),now,now,"FOOD_MARKET","330703","虚构活动地点",now.plusDays(1),now.plusDays(2));
        db.update("INSERT INTO food_market_application_policy(policy_ref,market_id,condition_codes,material_category_codes,policy_version,updated_by_account_id,updated_at) VALUES(?,(SELECT rp.market_id FROM food_market rp WHERE rp.market_ref=?),'[\"FOOD_SAFETY\"]','[\"MAT-ACT-001\",\"MAT-ACT-002\",\"MAT-ACT-003\"]',0,(SELECT rp.account_id FROM user_account rp WHERE rp.account_ref=?),?)",ref("pol"),ref,admin.ref(),now);
        return id("SELECT market_id FROM food_market WHERE market_ref=?",ref);
    }
    private void authorize(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO market_authorization (authorization_ref,organizer_id,market_id,organizer_member_id,authorization_scope_code,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,'APPLICATION_REVIEW_ASSIST',?,1,0,?,?,?)",ref("authz"),org,market,member,now,actor.id(),now,now);
    }
    private void assign(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusSeconds(1);
        db.update("INSERT INTO activity_reviewer_assignment (assignment_ref,organizer_id,market_id,organizer_member_id,assigned_at,is_current,version,assigned_by_account_id,change_reason,created_at,updated_at) VALUES (?,?,?,?,?,1,0,?,?,?,?)",ref("asg"),org,market,member,now,actor.id(),"T116 虚构逐场责任指定",now,now);
    }
    private void summary(long qualification,Actor owner,Actor reviewer,String code,String field,String value) {
        String ref=ref("mat"); LocalDateTime now=now();
        db.update("INSERT INTO merchant_certification_material(material_ref,certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,manually_confirmed_at,manually_confirmed_by_account_id,created_at,updated_at,version) VALUES(?,?,?,1,'REQUIRED','ACCEPTED',?,?,?,?,?,?,0)",ref,qualification,code,owner.id(),now,now,reviewer.id(),now,now);
        long id=id("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?",ref);
        db.update("INSERT INTO merchant_material_structured_field (merchant_material_id,field_code,field_value_summary,manually_confirmed,corrected_by_account_id,corrected_at,created_at,updated_at) VALUES (?,?,?,1,?,?,?,?)",id,field,value,reviewer.id(),now,now,now);
    }
    private void certification(Fixture f,boolean subject,boolean valid) {
        String table=subject?"merchant_certification":"merchant_certification";
        String pk=subject?"certification_id":"certification_id";
        String transition=subject?"merchant_certification_state_transition":"merchant_certification_state_transition";
        long id=id("SELECT "+pk+" FROM "+table+" WHERE merchant_id=? AND cert_kind_code=?",f.merchantId(),subject?"SUBJECT":"QUALIFICATION");
        db.update("UPDATE "+table+" SET current_effect_status_code=?,updated_at=?,version=version+1 WHERE "+pk+"=?",valid?"APPROVED_VALID":"INVALIDATED",now(),id);
        db.update("INSERT INTO "+transition+" ("+pk+",state_dimension_code,from_state_code,to_state_code,reason_code,actor_account_id,occurred_at) VALUES (?,'EFFECTIVENESS',?,?, 'T116_CONTROLLED_FIXTURE',?,?)",id,valid?"INVALIDATED":"APPROVED_VALID",valid?"APPROVED_VALID":"INVALIDATED",f.platformReviewer().id(),now());
    }
    private void organizer(Fixture f,boolean valid) {
        String event=ref("evt");
        audit.record(new AuditEvent(event,"SYSTEM",null,null,f.orgAId(),null,"T116_CONTROLLED_FIXTURE","ORGANIZER",f.orgA(),"SUCCESS",null,null,null,null,null,null,null,now()));
        String auditRef=scalar("SELECT audit_ref FROM audit_log WHERE event_key=?",String.class,event);
        db.update("UPDATE organizer SET cert_effect_status=?,cert_version=cert_version+1,cert_updated_at=? WHERE organizer_ref=?",valid?"APPROVED_VALID":"INVALIDATED",now(),f.orgA());
        db.update("INSERT INTO organizer_certification_history(history_ref,organizer_id,from_effect_status,to_effect_status,reason_code,reason_text,actor_account_id,occurred_at,version,audit_log_id) VALUES(?,(SELECT rp.organizer_id FROM organizer rp WHERE rp.organizer_ref=?),?,?,?,?,(SELECT rp.account_id FROM user_account rp WHERE rp.account_ref=?),?,0,(SELECT rp.audit_log_id FROM audit_log rp WHERE rp.audit_ref=?))",ref("hist"),f.orgA(),valid?"INVALIDATED":"APPROVED_VALID",valid?"APPROVED_VALID":"INVALIDATED","T116_CONTROLLED_FIXTURE","仅测试自有事实的失效/恢复",f.platformAdmin().ref(),now(),auditRef);
    }
    private int count(String sql,Object... args) { return db.queryForObject(sql,Integer.class,args); }
    private long id(String sql,Object... args) { return db.queryForObject(sql,Long.class,args); }
    private <T>T scalar(String sql,Class<T> type,Object... args) { return db.queryForObject(sql,type,args); }
    private static String key() { return UUID.randomUUID().toString().replace("-",""); }
    private static String ref(String prefix) { return prefix+"_"+key(); }
    private static LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
    private static KeyPair keys() { try { KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);return g.generateKeyPair(); } catch(Exception e) { throw new IllegalStateException(e); } }
    private static String pem(String type,byte[] bytes) { return "-----BEGIN "+type+"-----\n"+Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(bytes)+"\n-----END "+type+"-----"; }
    private record Actor(long id,String ref,String family) { }
    private record Fixture(Actor adminA,Actor adminB,Actor reviewerA,Actor reviewerB,Actor merchant,Actor otherMerchant,Actor platformAdmin,Actor platformReviewer,
                           String orgA,long orgAId,long adminAMember,String marketA,String marketA2,String marketB,long marketAId,long merchantId) { }
}
