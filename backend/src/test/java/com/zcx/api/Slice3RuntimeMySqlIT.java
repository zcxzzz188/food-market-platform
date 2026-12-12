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

/** 现有 MySQL/MinIO 上的真实 TCP 验收；前置认证异常为本用例自有事实的受控注入，不清理历史数据。 */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("it")
class Slice3RuntimeMySqlIT extends com.zcx.support.IsolatedTestDatabaseGuard {
    private static final KeyPair KEYS=keys();
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired RequiredAuditService audit;
    @LocalServerPort int port;
    private final HttpClient http=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @DynamicPropertySource
    static void security(DynamicPropertyRegistry p) {
        p.add("security.jwt.enabled",()->true); p.add("security.jwt.issuer",()->"slice3-it");
        p.add("security.jwt.audience",()->"slice3-it"); p.add("security.jwt.key-id",()->"slice3-it-key");
        p.add("security.jwt.private-key",()->pem("PRIVATE KEY",KEYS.getPrivate().getEncoded()));
        p.add("security.jwt.public-key",()->pem("PUBLIC KEY",KEYS.getPublic().getEncoded()));
        p.add("security.jwt.csrf-secret",()->"slice3-it-csrf-secret-20261202-abcdefghijklmnopqrstuvwxyz");
    }

    @Test
    void fixedFlowCreatesPerMarketSnapshotsAndScopesEveryReadAndDecision() throws Exception {
        Fixture f=fixture(false);
        JsonNode a=submit(f,f.marketA(),List.of(extra("MAT-ACT-004","固定商户差异说明",List.of())));
        JsonNode b=submit(f,f.marketA2(),List.of());
        JsonNode otherTenant=submit(f,f.marketB(),List.of());
        assertNotEquals(a.path("certificationCheck").path("checkRef").asText(),b.path("certificationCheck").path("checkRef").asText());
        assertNotEquals(a.path("certificationCheck").path("checkRef").asText(),otherTenant.path("certificationCheck").path("checkRef").asText());
        assertFalse(a.path("certificationCheck").toString().contains("candidateResultJson"));
        assertFalse(a.path("certificationCheck").toString().contains("objectRef"));
        String ref=a.path("applicationRef").asText();
        assertEquals(404,raw("GET",app(ref),f.otherMerchant(),null,null).statusCode());
        assertEquals(404,raw("GET",app(ref),f.adminB(),null,null).statusCode());
        assertEquals(404,raw("GET",app(otherTenant.path("applicationRef").asText()),f.adminA(),null,null).statusCode());
        assertEquals(403,raw("GET",app(ref),f.platformAdmin(),null,null).statusCode());
        assertEquals(401,raw("GET",app(ref),null,null,null).statusCode());
        assertEquals(404,raw("GET","/markets/"+f.marketB()+"/applications",f.adminA(),null,null).statusCode());
        call("GET","/markets/"+f.marketA()+"/applications?pageNum=1&pageSize=1",f.adminA(),null,200);
        assertEquals(400,raw("GET","/markets/"+f.marketA()+"/applications?pageSize=101",f.adminA(),null,null).statusCode());
        review(f,ref,"MISMATCH","MATCH","MATCH",f.reviewerA(),200);
        assertEquals("READY",get(f,ref).path("statusCode").asText());
        call("POST",app(ref)+"/special-confirmations",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","ALLOW_CONTINUE","basisSummary","固定商户不得进入摊贩专项"),422);
        decide(f,ref,f.platformAdmin(),"ALLOW",403); decide(f,ref,f.platformReviewer(),"ALLOW",403);
        decide(f,ref,f.adminA(),"ALLOW",422);
        JsonNode decided=decide(f,ref,f.reviewerA(),"ALLOW",200);
        assertEquals("DECIDED",decided.path("statusCode").asText());
        assertEquals("ALLOW",decided.path("decisions").get(0).path("conclusionCode").asText());
        call("POST",app(ref)+"/withdrawals",f.merchant(),command(version(f,ref)),422);
        call("GET",app(ref)+"/history?pageNum=1&pageSize=2",f.reviewerA(),null,200);
        assertEquals(1,count("SELECT COUNT(*) FROM participation_decision WHERE application_id=(SELECT application_id FROM activity_application WHERE application_ref=?)",ref));
        System.out.println("T112_TCP fixed=true independentSnapshots=true tenantIsolation=true application="+ref);
    }

    @Test
    void stallMismatchRequiresSpecialAndSupportCanBeSupplementedWithoutChangingPlatformFacts() throws Exception {
        Fixture f=fixture(true); JsonNode submitted=submit(f,f.marketA(),List.of()); String ref=submitted.path("applicationRef").asText();
        review(f,ref,"MISMATCH","UNCLEAR","MATCH",f.reviewerA(),200);
        assertTrue(get(f,ref).path("specialRequired").asBoolean());
        decide(f,ref,f.reviewerA(),"ALLOW",422);
        call("POST",app(ref)+"/special-confirmations",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","SUPPLEMENT_REQUIRED",
                "basisSummary","需要本场地点和时段的专项依据","dueAt",now().plusHours(1).toString()),200);
        assertEquals(1,count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_state_code='PENDING' AND source_event_key LIKE ?",f.merchant().id(),"ADMISSION:"+ref+":%"));
        call("POST",app(ref)+"/material-updates",f.merchant(),submission(version(f,ref),"虚构食品项目",List.of(extra("MAT-ACT-005","虚构本活动专项支持说明",List.of()))),202);
        call("POST",app(ref)+"/special-confirmations",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","ALLOW_CONTINUE","basisSummary","人工核对虚构属地依据，仅允许本活动继续"),200);
        decide(f,ref,f.reviewerA(),"ALLOW",200);
        assertEquals(0L,scalar("SELECT version FROM merchant_certification WHERE cert_kind_code='SUBJECT' AND merchant_id=?",Long.class,f.merchantId()));
        assertEquals(0L,scalar("SELECT version FROM merchant_certification WHERE cert_kind_code='QUALIFICATION' AND merchant_id=?",Long.class,f.merchantId()));
        assertEquals(2,get(f,ref).path("specialConfirmations").size());
        String matched=submit(f,f.marketA2(),List.of()).path("applicationRef").asText();
        review(f,matched,"MATCH","MATCH","MATCH",f.reviewerA(),200);
        assertFalse(get(f,matched).path("specialRequired").asBoolean()); decide(f,matched,f.reviewerA(),"ALLOW",200);
        System.out.println("T112_TCP stallSpecial=true noPlatformWrite=true matchedStallBypass=true application="+ref);
    }

    @Test
    void specialDenialNeverAutomaticallyAllowsParticipation() throws Exception {
        Fixture f=fixture(true); String ref=submit(f,f.marketA(),List.of()).path("applicationRef").asText();
        review(f,ref,"UNCLEAR","MATCH","MATCH",f.reviewerA(),200);
        call("POST",app(ref)+"/special-confirmations",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","DENY_CONTINUE","basisSummary","虚构依据仍不能满足本场地点条件"),200);
        decide(f,ref,f.reviewerA(),"ALLOW",422); decide(f,ref,f.reviewerA(),"DENY",200);
    }

    @Test
    void preDecisionCertificationLossRequiresOwnerConfirmationEvenWhenLossAndRecoveryOccurBetweenChecks() throws Exception {
        Fixture f=fixture(false); String ref=ready(f);
        certification(f,true,false);
        HttpResponse<String> refused=raw("POST",app(ref)+"/decisions",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","ALLOW","reasonSummary","必须在失效检查点拒绝"),key());
        assertEquals(422,refused.statusCode()); assertEquals(422032,json.readTree(refused.body()).path("code").asInt());
        assertEquals("PAUSED_CERTIFICATION",get(f,ref).path("statusCode").asText());
        certification(f,true,true);
        check(f,ref); assertEquals("WAITING_MERCHANT_CONFIRMATION",get(f,ref).path("statusCode").asText());
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),422);
        call("POST",app(ref)+"/continuation-confirmations",f.otherMerchant(),command(version(f,ref)),404);
        call("POST",app(ref)+"/continuation-confirmations",f.merchant(),command(version(f,ref)),200);
        assertEquals("WAITING_ORGANIZER_RECHECK",get(f,ref).path("statusCode").asText());
        decide(f,ref,f.reviewerA(),"ALLOW",422);
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,ref,f.reviewerA(),"ALLOW",200);
        Fixture missed=fixture(false); String missedRef=ready(missed);
        certification(missed,false,false); certification(missed,false,true); check(missed,missedRef);
        assertEquals("WAITING_MERCHANT_CONFIRMATION",get(missed,missedRef).path("statusCode").asText());
        System.out.println("T112_TCP beforeDecisionRecovery=true missedInvalidationDetected=true application="+ref);
    }

    @Test
    void postDecisionLossAndSubstantiveChangesAppendLinkedDecisionsAndKeepApplicationDecided() throws Exception {
        Fixture f=fixture(false); String ref=ready(f); JsonNode original=decide(f,ref,f.reviewerA(),"ALLOW",200);
        String oldDecision=original.path("decisions").get(0).path("decisionRef").asText();
        certification(f,false,false); check(f,ref);
        JsonNode paused=get(f,ref); assertEquals("DECIDED",paused.path("statusCode").asText());
        assertEquals("ALLOW",paused.path("decisions").get(0).path("conclusionCode").asText());
        assertEquals("WAITING_CERTIFICATION_REASSESSMENT",paused.path("decisions").get(0).path("effectStatusCode").asText());
        certification(f,false,true); check(f,ref);
        call("POST",app(ref)+"/continuation-confirmations",f.merchant(),command(version(f,ref)),422);
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200);
        JsonNode next=decide(f,ref,f.reviewerA(),"ALLOW",200);
        assertEquals(oldDecision,next.path("decisions").get(0).path("previousDecisionRef").asText());
        call("POST",app(ref)+"/material-updates",f.merchant(),submission(version(f,ref),"变更后的虚构食品项目",List.of()),202);
        assertEquals("DECIDED",get(f,ref).path("statusCode").asText());
        decide(f,ref,f.reviewerA(),"ALLOW",422); review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200);
        JsonNode finalDecision=decide(f,ref,f.reviewerA(),"DENY",200);
        assertEquals(3,finalDecision.path("decisions").size());
        assertEquals("ALLOW",scalar("SELECT conclusion_code FROM participation_decision WHERE decision_ref=?",String.class,oldDecision));
        System.out.println("T112_TCP postDecisionRecovery=true decisionChain=3 originalPreserved=true application="+ref);
    }

    @Test
    void organizerRecoveryDoesNotAddMerchantConfirmationAndDoesNotEraseMerchantRecoveryGate() throws Exception {
        Fixture f=fixture(false); String ref=ready(f);
        organizer(f,false); check(f,ref); assertEquals("PAUSED_ORGANIZER",get(f,ref).path("statusCode").asText());
        organizer(f,true); check(f,ref); assertEquals("WAITING_ORGANIZER_RECHECK",get(f,ref).path("statusCode").asText());
        call("POST",app(ref)+"/continuation-confirmations",f.merchant(),command(version(f,ref)),422);
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,ref,f.reviewerA(),"ALLOW",200);
        Fixture both=fixture(false); String bothRef=ready(both);
        certification(both,true,false); check(both,bothRef); certification(both,true,true);
        organizer(both,false); check(both,bothRef); organizer(both,true); check(both,bothRef);
        assertEquals("WAITING_MERCHANT_CONFIRMATION",get(both,bothRef).path("statusCode").asText());
    }

    @Test
    void meaningfulMarketAndReferencedMaterialChangesRequireReviewButUnrelatedEditsDoNot() throws Exception {
        Fixture f=fixture(false); String ref=submit(f,f.marketA(),List.of(extra("MAT-ACT-004","未被决定引用的差异辅助说明",List.of()))).path("applicationRef").asText();
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200);
        call("POST",app(ref)+"/material-updates",f.merchant(),submission(version(f,ref),"虚构食品项目",List.of(extra("MAT-ACT-004","仅排版修订，无关辅助说明",List.of()))),202);
        assertEquals("READY",get(f,ref).path("statusCode").asText());
        db.update("UPDATE food_market SET application_status='STOPPED' WHERE market_ref=?",f.marketA());
        call("PATCH","/markets/"+f.marketA(),f.adminA(),Map.of("expectedVersion",0,"displayName","仅名称排版变化"),200);
        assertEquals("READY",get(f,ref).path("statusCode").asText());
        call("PATCH","/markets/"+f.marketA(),f.adminA(),Map.of("expectedVersion",1,"venueSummary","新虚构活动地点"),200);
        assertEquals("REVIEW_REQUIRED",get(f,ref).path("statusCode").asText());
        call("PATCH","/markets/"+f.marketA(),f.adminA(),Map.of("expectedVersion",2,"venueSummary","虚构活动地点"),200);
        assertEquals("REVIEW_REQUIRED",get(f,ref).path("statusCode").asText());
        review(f,ref,"MATCH","MATCH","MATCH",f.reviewerA(),200); decide(f,ref,f.reviewerA(),"ALLOW",200);
        assertEquals("STOPPED",scalar("SELECT application_status FROM food_market WHERE market_ref=?",String.class,f.marketA()));
        assertEquals("CREATED_NOT_OPEN",scalar("SELECT lifecycle_status FROM food_market WHERE market_ref=?",String.class,f.marketA()));
        assertEquals("UNPUBLISHED",scalar("SELECT public_status FROM food_market WHERE market_ref=?",String.class,f.marketA()));
    }

    @Test
    void withdrawalCorrectionsAndCurrentResponsibilityAreVersionedAndIdempotent() throws Exception {
        Fixture f=fixture(false); String ref=submit(f,f.marketA(),List.of()).path("applicationRef").asText();
        String idem=key(); Map<String,Object> request=command(version(f,ref));
        JsonNode first=callKey("POST",app(ref)+"/withdrawals",f.merchant(),request,200,idem);
        callKey("POST",app(ref)+"/withdrawals",f.merchant(),request,200,idem);
        assertEquals("WITHDRAWN",first.path("statusCode").asText());
        assertEquals(1,count("SELECT COUNT(*) FROM activity_application_state_transition t JOIN activity_application a ON a.application_id=t.application_id WHERE a.application_ref=? AND t.to_state_code='WITHDRAWN'",ref));
        String next=submit(f,f.marketA(),List.of()).path("applicationRef").asText();
        assertNotEquals(ref,next);
        call("POST",app(next)+"/correction-requests",f.reviewerA(),Map.of("expectedVersion",version(f,next),"affectedScope","经营项目说明","reasonSummary","请补足虚构项目说明","dueAt",now().plusHours(1).toString()),202);
        assertEquals("CORRECTION_REQUIRED",get(f,next).path("statusCode").asText());
        call("POST",app(next)+"/submissions",f.merchant(),submission(version(f,next),"虚构食品项目",List.of()),202);
        db.update("UPDATE activity_reviewer_assignment SET is_current=FALSE,ended_at=?,updated_at=?,version=version+1 WHERE market_id=? AND is_current=TRUE",now(),now(),f.marketAId());
        assign(f.marketAId(),f.orgAId(),f.adminAMember(),f.adminA());
        review(f,next,"MATCH","MATCH","MATCH",f.reviewerA(),422);
        review(f,next,"MATCH","MATCH","MATCH",f.adminA(),200); decide(f,next,f.adminA(),"ALLOW",200);
        call("POST",app(next)+"/reassessment-requests",f.adminA(),command(version(f,next)),202);
        long v=version(f,next);
        call("POST",app(next)+"/reviews",f.adminA(),reviewBody(v-1,"MATCH","MATCH","MATCH"),409);
        assertEquals(v,version(f,next));
    }

    @Test
    void invalidEligibilityClosedWindowsAndFailedFilesNeverBecomeSubmittedOrLeakPlatformOriginals() throws Exception {
        Fixture f=fixture(false);
        String draft=call("POST","/markets/"+f.marketA()+"/applications",f.merchant(),null,201).path("applicationRef").asText();
        assertEquals(0,get(f,draft).path("currentActivityBasis").path("policyVersion").asLong());
        assertTrue(get(f,draft).path("certificationCheck").isNull());
        db.update("UPDATE merchant_certification SET expires_at=? WHERE cert_kind_code='QUALIFICATION' AND merchant_id=?",now().minusHours(1),f.merchantId());
        call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of()),422);
        assertEquals("DRAFT",get(f,draft).path("statusCode").asText());
        db.update("UPDATE merchant_certification SET expires_at=? WHERE cert_kind_code='QUALIFICATION' AND merchant_id=?",now().plusYears(1),f.merchantId());
        call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of(extra("MAT-ACT-004","引用不存在文件",List.of(ref("obj"))))),403);
        assertEquals("DRAFT",get(f,draft).path("statusCode").asText());
        Map<String,Object> forbidden=submission(0,"虚构食品项目",List.of(extra("MAT-NC-001","不得采集",List.of())));
        call("POST",app(draft)+"/submissions",f.merchant(),forbidden,400);
        assertEquals(0,count("SELECT COUNT(*) FROM activity_application_material m JOIN activity_application a ON a.application_id=m.application_id WHERE a.application_ref=?",draft));
        db.update("UPDATE food_market SET application_status='STOPPED' WHERE market_ref=?",f.marketA());
        call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of()),422);
    }

    @Test
    void concurrentSubmissionCannotCreateTwoCurrentApplications() throws Exception {
        Fixture f=fixture(false);
        CompletableFuture<HttpResponse<String>> one=CompletableFuture.supplyAsync(()->uncheckedDraft(f));
        CompletableFuture<HttpResponse<String>> two=CompletableFuture.supplyAsync(()->uncheckedDraft(f));
        List<Integer> statuses=List.of(one.join().statusCode(),two.join().statusCode());
        assertTrue(statuses.contains(201)); assertTrue(statuses.contains(409));
        assertEquals(1,count("SELECT COUNT(*) FROM activity_application WHERE market_id=? AND merchant_id=? AND current_marker=TRUE",f.marketAId(),f.merchantId()));
    }

    private HttpResponse<String> uncheckedDraft(Fixture f) {
        try { return raw("POST","/markets/"+f.marketA()+"/applications",f.merchant(),null,key()); }
        catch(Exception e) { throw new RuntimeException(e); }
    }

    @Test
    void recoveryMayExplicitlyReuseStillApplicableClosedSpecialOnlyWithinSameActivity() throws Exception {
        Fixture f=fixture(true); String ref=submit(f,f.marketA(),List.of()).path("applicationRef").asText();
        review(f,ref,"MISMATCH","MATCH","MATCH",f.reviewerA(),200);
        JsonNode special=call("POST",app(ref)+"/special-confirmations",f.reviewerA(),Map.of("expectedVersion",version(f,ref),"conclusionCode","ALLOW_CONTINUE","basisSummary","虚构本场地点专项依据仍有效"),200);
        String specialRef=special.path("specialConfirmations").get(0).path("specialRef").asText();
        certification(f,true,false); check(f,ref); certification(f,true,true); check(f,ref);
        call("POST",app(ref)+"/continuation-confirmations",f.merchant(),command(version(f,ref)),200);
        Map<String,Object> body=new HashMap<>(reviewBody(version(f,ref),"MISMATCH","MATCH","MATCH"));
        body.put("reusableSpecialRef",specialRef);
        JsonNode checked=call("POST",app(ref)+"/reviews",f.reviewerA(),body,200);
        assertEquals("READY",checked.path("statusCode").asText()); assertTrue(checked.path("specialSatisfied").asBoolean());
        assertEquals(1,checked.path("specialConfirmations").size());
        decide(f,ref,f.reviewerA(),"ALLOW",200);
        String other=submit(f,f.marketA2(),List.of()).path("applicationRef").asText();
        Map<String,Object> foreign=new HashMap<>(reviewBody(version(f,other),"MISMATCH","MATCH","MATCH"));
        foreign.put("reusableSpecialRef",specialRef);
        call("POST",app(other)+"/reviews",f.reviewerA(),foreign,422);
    }

    @Test
    void activityFilesArePrivateAndCannotReusePlatformOriginalsOrOtherApplications() throws Exception {
        Fixture f=fixture(false);
        byte[] business=sample("T112_BUSINESS_SAMPLE","f100670a4771d25dfef62fa847dddad0c8d802df47be085e74494b1d5dd92392");
        byte[] food=sample("T112_FOOD_SAMPLE","d3359d806d3b59e897e694884c4d1a08b35cd11ca7f9c9c50ecc8c50abfdd6dc");
        String platformFile=upload(f,business,"MERCHANT_CERTIFICATION_MATERIAL");
        long subject=id("SELECT certification_id FROM merchant_certification WHERE cert_kind_code='SUBJECT' AND merchant_id=?",f.merchantId());
        String materialRef=ref("mat");
        db.update("INSERT INTO merchant_certification_material(material_ref,certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,created_at,updated_at,version) VALUES(?,?,'MAT-FS-001',1,'REQUIRED','ACCEPTED',?,?,?,?,0)",materialRef,subject,f.merchant().id(),now(),now(),now());
        long material=id("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?",materialRef);
        long file=id("SELECT file_metadata_id FROM file_metadata WHERE object_ref=?",platformFile);
        db.update("INSERT INTO merchant_certification_material_file_link (merchant_material_id,file_metadata_id,created_at,version) VALUES (?,?,?,0)",material,file,now());
        db.update("UPDATE file_metadata SET lifecycle_status_code='BOUND',version=version+1 WHERE file_metadata_id=?",file);
        String draft=call("POST","/markets/"+f.marketA()+"/applications",f.merchant(),null,201).path("applicationRef").asText();
        call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of(extra("MAT-ACT-004","不能引用平台原件",List.of(platformFile)))),403);
        String copied=upload(f,business,"ACTIVITY_ADMISSION_MATERIAL");
        call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of(extra("MAT-ACT-004","不能换引用复制平台原件",List.of(copied)))),403);
        String activityFile=upload(f,food,"ACTIVITY_ADMISSION_MATERIAL");
        JsonNode application=call("POST",app(draft)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of(extra("MAT-ACT-004","虚构活动支持文件",List.of(activityFile)))),202);
        String activityMaterial=null;
        for(JsonNode m:application.path("materials")) { if("MAT-ACT-004".equals(m.path("materialCode").asText())) { activityMaterial=m.path("materialRef").asText(); } }
        assertNotNull(activityMaterial);
        String download=app(draft)+"/materials/"+activityMaterial+"/files/"+activityFile;
        HttpResponse<String> read=raw("GET",download,f.reviewerA(),null,null);
        assertEquals(200,read.statusCode());
        HttpRequest request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1"+download))
                .header("Authorization","Bearer "+jwt.issueAccess(f.merchant().ref(),f.merchant().family(),Instant.now()).value()).build();
        HttpResponse<byte[]> bytes=http.send(request,HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200,bytes.statusCode()); assertArrayEquals(food,bytes.body());
        assertEquals("no-store",bytes.headers().firstValue("Cache-Control").orElse(""));
        assertEquals(404,raw("GET",download,f.adminB(),null,null).statusCode());
        assertEquals(404,raw("GET",download,f.otherMerchant(),null,null).statusCode());
        String other=call("POST","/markets/"+f.marketA2()+"/applications",f.merchant(),null,201).path("applicationRef").asText();
        call("POST",app(other)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of(extra("MAT-ACT-004","不可复用其他活动内部文件",List.of(activityFile)))),403);
        assertEquals("DRAFT",get(f,other).path("statusCode").asText());
        assertEquals(2,count("SELECT COUNT(*) FROM audit_log WHERE action_code='ACTIVITY_MATERIAL_READ' AND target_ref=?",draft));
        String merchantRef=get(f,draft).path("merchantRef").asText();
        call("POST","/merchants/"+merchantRef+"/subject-certifications/submissions",f.merchant(),Map.of("expectedVersion",0,
                "processKindCode","NORMAL_UPDATE","agencyProofRequired",false,"materials",List.of(Map.of("materialCode","MAT-FS-001","fileRefs",List.of(activityFile)))),403);
    }

    @Test
    void requiredTodoFailureRollsBackSubmissionSnapshotAndAudit() throws Exception {
        Fixture f=fixture(false);
        String ref=call("POST","/markets/"+f.marketA()+"/applications",f.merchant(),null,201).path("applicationRef").asText();
        db.update("UPDATE activity_reviewer_assignment SET is_current=FALSE,ended_at=?,updated_at=?,version=version+1 WHERE market_id=?",now(),now(),f.marketAId());
        db.update("UPDATE account_role SET revoked_at=? WHERE account_id=?",now(),f.adminA().id());
        call("POST",app(ref)+"/submissions",f.merchant(),submission(0,"虚构食品项目",List.of()),503);
        assertEquals("DRAFT",get(f,ref).path("statusCode").asText()); assertEquals(0,version(f,ref));
        assertEquals(0,count("SELECT COUNT(*) FROM application_certification_check c JOIN activity_application a ON a.application_id=c.application_id WHERE a.application_ref=?",ref));
        assertEquals(0,count("SELECT COUNT(*) FROM audit_log WHERE action_code='ADMISSION_SUBMITTED' AND target_ref=?",ref));
    }

    @Test
    void revokedReviewAuthorizationStopsCurrentAssigneeAndRoutesGovernanceToAdmin() throws Exception {
        Fixture f=fixture(false); String ref=ready(f);
        db.update("UPDATE market_authorization SET revoked_at=?,is_current=FALSE,version=version+1,updated_at=? WHERE market_id=?",now(),now(),f.marketAId());
        decide(f,ref,f.reviewerA(),"ALLOW",404); check(f,ref);
        assertEquals(1,count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_type_code='ADMISSION_RESPONSIBILITY_GOVERNANCE' AND todo_state_code='PENDING' AND source_event_key LIKE ?",f.adminA().id(),"ADMISSION:"+ref+":%"));
        decide(f,ref,f.adminA(),"ALLOW",422);
    }

    private byte[] sample(String variable,String hash) throws Exception {
        String path=System.getenv(variable); assertNotNull(path,"必须提供 T103 虚构样例路径");
        byte[] bytes=Files.readAllBytes(Path.of(path)); assertEquals(hash,Sha256.hex(bytes)); return bytes;
    }
    private String upload(Fixture f,byte[] bytes,String purpose) throws Exception {
        JsonNode intent=call("POST","/files/upload-intents",f.merchant(),Map.of("businessPurposeCode",purpose,"objectMime","image/png","objectSizeBytes",bytes.length,"objectSha256",Sha256.hex(bytes)),201);
        String fileRef=intent.path("fileRef").asText(); String boundary="t112"+key();
        byte[] begin=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fictional-sample.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] end=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpRequest request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/files/"+fileRef+"/complete"))
                .header("Authorization","Bearer "+jwt.issueAccess(f.merchant().ref(),f.merchant().family(),Instant.now()).value())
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
    private Map<String,Object> command(long version) { return Map.of("expectedVersion",version,"reasonSummary","T112 虚构事实人工处理"); }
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
        db.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,registration_completed_at,created_at,updated_at,version) VALUES (?,?,?,?,?,'REGISTRATION_COMPLETED',?,?,?,0)",merchantRef,merchant.id(),stall?"FOOD_STALL":"FIXED_FOOD_MERCHANT","T112 虚构商户",Sha256.hex(key()),now,now,now);
        long id=id("SELECT merchant_id FROM merchant WHERE merchant_ref=?",merchantRef);
        db.update("INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decided_by_account_id,decided_at,effective_at,expires_at,created_at,updated_at,version,cert_kind_code) VALUES(?,?,1,1,'APPROVED_VALID','FIRST','FIRST','CLOSED','APPROVED',?,?,?,?,?,?,0,'SUBJECT')",ref("scert"),id,certReviewer.id(),now,now.minusDays(1),now.plusYears(1),now,now);
        db.update("INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decided_by_account_id,decided_at,effective_at,expires_at,subject_applicability_gate_code,created_at,updated_at,version,cert_kind_code) VALUES(?,?,1,1,'APPROVED_VALID','FIRST','FIRST','CLOSED','APPROVED',?,?,?,?,'CLEAR',?,?,0,'QUALIFICATION')",ref("qcert"),id,certReviewer.id(),now,now.minusDays(1),now.plusYears(1),now,now);
        long qual=id("SELECT certification_id FROM merchant_certification WHERE cert_kind_code='QUALIFICATION' AND merchant_id=?",id);
        if(stall) { summary(qual,merchant,certReviewer,"MAT-VQ-002","VQ_LOCATION_TIME_JURISDICTION_SUMMARY","虚构地点与时段摘要"); summary(qual,merchant,certReviewer,"MAT-VQ-003","VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY","虚构食品项目与有效期摘要"); }
        else { summary(qual,merchant,certReviewer,"MAT-FQ-004","FQ_MINIMUM_QUALIFICATION_SUMMARY","人工确认的虚构最小经营资质摘要"); }
        return new Fixture(adminA,adminB,reviewerA,reviewerB,merchant,other,platform,certReviewer,orgA,orgAId,adminMember,marketA,marketA2,marketB,a,id);
    }
    private Actor actor(String role) {
        String ref=ref("acct"),family=ref("fam"); LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,'ACTIVE',?,?)",ref,"t112_"+key(),"test-only-not-used-for-login",now,now);
        long id=id("SELECT account_id FROM user_account WHERE account_ref=?",ref);
        db.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) SELECT ?,role_id,?,? FROM business_role WHERE role_code=?",id,now,now,role);
        db.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",ref("jti"),family,Sha256.hex(key()),id,now,now.plusDays(1),now,now);
        return new Actor(id,ref,family);
    }
    private long organization(String ref,Actor actor) {
        LocalDateTime now=now(); db.update("INSERT INTO organizer(organizer_ref,display_name,created_by_account_id,version,created_at,updated_at) VALUES(?,?,?,0,?,?)",ref,"T112 虚构组织",actor.id(),now,now);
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
        db.update("INSERT INTO food_market (market_ref,organizer_id,display_name,created_by_account_id,version,created_at,updated_at,category_code,region_code,venue_summary,planned_start_at,planned_end_at,lifecycle_status,application_status,public_status,demo_data_flag) VALUES (?,?,?,?,0,?,?,?,?,?,?,?,'CREATED_NOT_OPEN','OPEN','UNPUBLISHED',1)",ref,org,"T112 虚构市集",admin.id(),now,now,"FOOD_MARKET","330703","虚构活动地点",now.plusDays(1),now.plusDays(2));
        db.update("INSERT INTO food_market_application_policy(policy_ref,market_id,condition_codes,material_category_codes,policy_version,updated_by_account_id,updated_at) VALUES(?,(SELECT rp.market_id FROM food_market rp WHERE rp.market_ref=?),'[\"FOOD_SAFETY\"]','[\"MAT-ACT-001\",\"MAT-ACT-002\",\"MAT-ACT-003\"]',0,(SELECT rp.account_id FROM user_account rp WHERE rp.account_ref=?),?)",ref("pol"),ref,admin.ref(),now);
        return id("SELECT market_id FROM food_market WHERE market_ref=?",ref);
    }
    private void authorize(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO market_authorization (authorization_ref,organizer_id,market_id,organizer_member_id,authorization_scope_code,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,'APPLICATION_REVIEW_ASSIST',?,1,0,?,?,?)",ref("authz"),org,market,member,now,actor.id(),now,now);
    }
    private void assign(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusSeconds(1);
        db.update("INSERT INTO activity_reviewer_assignment (assignment_ref,organizer_id,market_id,organizer_member_id,assigned_at,is_current,version,assigned_by_account_id,change_reason,created_at,updated_at) VALUES (?,?,?,?,?,1,0,?,?,?,?)",ref("asg"),org,market,member,now,actor.id(),"T112 虚构逐场责任指定",now,now);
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
        db.update("INSERT INTO "+transition+" ("+pk+",state_dimension_code,from_state_code,to_state_code,reason_code,actor_account_id,occurred_at) VALUES (?,'EFFECTIVENESS',?,?, 'T112_CONTROLLED_FIXTURE',?,?)",id,valid?"INVALIDATED":"APPROVED_VALID",valid?"APPROVED_VALID":"INVALIDATED",f.platformReviewer().id(),now());
    }
    private void organizer(Fixture f,boolean valid) {
        String event=ref("evt");
        audit.record(new AuditEvent(event,"SYSTEM",null,null,f.orgAId(),null,"T112_CONTROLLED_FIXTURE","ORGANIZER",f.orgA(),"SUCCESS",null,null,null,null,null,null,null,now()));
        String auditRef=scalar("SELECT audit_ref FROM audit_log WHERE event_key=?",String.class,event);
        db.update("UPDATE organizer SET cert_effect_status=?,cert_version=cert_version+1,cert_updated_at=? WHERE organizer_ref=?",valid?"APPROVED_VALID":"INVALIDATED",now(),f.orgA());
        db.update("INSERT INTO organizer_certification_history(history_ref,organizer_id,from_effect_status,to_effect_status,reason_code,reason_text,actor_account_id,occurred_at,version,audit_log_id) VALUES(?,(SELECT rp.organizer_id FROM organizer rp WHERE rp.organizer_ref=?),?,?,?,?,(SELECT rp.account_id FROM user_account rp WHERE rp.account_ref=?),?,0,(SELECT rp.audit_log_id FROM audit_log rp WHERE rp.audit_ref=?))",ref("hist"),f.orgA(),valid?"INVALIDATED":"APPROVED_VALID",valid?"APPROVED_VALID":"INVALIDATED","T112_CONTROLLED_FIXTURE","仅测试自有事实的失效/恢复",f.platformAdmin().ref(),now(),auditRef);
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
