package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.Sha256;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.security.JwtService;
import com.zcx.service.audit.RequiredAuditService;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** 现有 MySQL 上新增自有虚构认证前置；结束检查、归档、公开全部走真实 HTTP，不清表。 */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("it")
class Slice5RuntimeMySqlIT extends com.zcx.support.IsolatedTestDatabaseGuard {
    private static final KeyPair KEYS=keys();
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean RequiredAuditService audit;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean com.zcx.service.notice.NoticeService notice;
    @LocalServerPort int port;
    private final HttpClient http=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    @DynamicPropertySource static void security(DynamicPropertyRegistry p) {
        p.add("security.jwt.enabled",()->true); p.add("security.jwt.issuer",()->"slice5-it");
        p.add("security.jwt.audience",()->"slice5-it"); p.add("security.jwt.key-id",()->"slice5-it-key");
        p.add("security.jwt.private-key",()->pem("PRIVATE KEY",KEYS.getPrivate().getEncoded()));
        p.add("security.jwt.public-key",()->pem("PUBLIC KEY",KEYS.getPublic().getEncoded()));
        p.add("security.jwt.csrf-secret",()->"slice5-it-csrf-secret-20261203-abcdefghijklmnopqrstuvwxyz");
    }

    @Test void normalCompletionRequiresEndCheckAndPreservesThreeAxesAndHistory() throws Exception {
        Scene s=scene(); Fixture f=s.f();
        call("POST",close(f,"end-checks"),f.adminA(),cmd(0),422);
        end(f,"fact-end");
        call("POST",close(f,"normal-completions"),f.adminA(),cmd(0),422);
        JsonNode check=call("POST",close(f,"end-checks"),f.adminA(),cmd(0),200);
        assertEquals(0,total(check));
        assertTrue(check.path("latestCheck").path("certificationSnapshot").asText().contains("subjectUnavailable"));
        JsonNode done=call("POST",close(f,"normal-completions"),f.adminA(),cmd(1),200);
        assertEquals("NORMAL_COMPLETED",done.path("stateCode").asText());
        call("POST",close(f,"end-checks"),f.adminA(),cmd(2),422);
        assertEquals(2,call("GET",close(f,"end-checks")+"?pageNum=1&pageSize=1",f.adminA(),null,200).path("total").asInt());
        JsonNode m=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        assertEquals("FACT_ENDED",m.path("lifecycleStatus").asText());
        assertEquals("STOPPED",m.path("applicationStatus").asText());
        assertEquals("UNPUBLISHED",m.path("publicStatus").asText());
        call("GET",close(f,"completion"),f.adminB(),null,404);
        for(Actor actor:List.of(f.merchant(),f.reviewerA(),f.platformAdmin())) call("GET",close(f,"completion"),actor,null,403);
        assertEquals(0,count("SELECT COUNT(*) FROM todo_item WHERE market_id=? AND todo_type_code='MARKET_CLOSEOUT_REVIEW' AND todo_state_code='PENDING'",f.marketAId()));
    }
    @Test void ruleAOpenRectificationForcesMinimalArchiveAndLaterResolutionCannotRewriteIt() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL");
        JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL"); policy(f);
        JsonNode issue=issue(f,s.site(),inspection.path("inspectionRef").asText(),false);
        String rect=issue.path("rectificationRef").asText();
        caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","归档前已提交等待复查","fileRefs",List.of()));
        end(f,"fact-end"); assertMinimal(f,1,0,0);
        assertFrozenRectification(f,s.site(),inspection.path("inspectionRef").asText(),rect);
        db.update("UPDATE market_closeout SET state_code='NORMAL_COMPLETED' WHERE market_id=?",f.marketAId());
        assertFrozenRectification(f,s.site(),inspection.path("inspectionRef").asText(),rect);
        db.update("UPDATE market_closeout SET state_code='MINIMAL_ARCHIVED' WHERE market_id=?",f.marketAId());
        db.update("UPDATE food_market SET lifecycle_status='CANCELED' WHERE market_id=?",f.marketAId());
        assertFrozenRectification(f,s.site(),inspection.path("inspectionRef").asText(),rect);
        call("POST",close(f,"normal-completions"),f.adminA(),cmd(2),422);
        JsonNode original=call("GET",close(f,"completion"),f.adminA(),null,200);
        assertEquals("MINIMAL_ARCHIVED",original.path("stateCode").asText());
        assertEquals(1,original.path("latestCheck").path("openRectifications").asInt());
        assertEquals("ABNORMAL",scalar("SELECT outcome_code FROM onsite_inspection WHERE inspection_ref=?",String.class,inspection.path("inspectionRef").asText()));
    }
    @Test void ruleAUnhandledAbnormalInspectionForcesMinimalArchive() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL"); inspect(f.reviewerA(),s.site(),"ABNORMAL");
        end(f,"fact-end"); assertMinimal(f,0,1,0);
    }
    @Test void ruleAEachUnverifiedOrExceptionalAttendanceForcesMinimalArchive() throws Exception {
        for(String kind:List.of("MANUAL_MISSING","OFFLINE_PENDING","LATE_PENDING","EXCEPTION")) {
            Scene s=scene(); Fixture f=s.f();
            attend(f.reviewerA(),s.site(),kind.equals("EXCEPTION")?"OFFLINE_PENDING":kind);
            if(kind.equals("EXCEPTION")) siteCommand(f.reviewerA(),s.site(),"attendance-confirmations",Map.of("conclusionCode","EXCEPTION","reasonSummary","T119 核对后异常"));
            end(f,"fact-end"); assertMinimal(f,0,0,1);
        }
    }
    @Test void publicScopeContractsAtFactEndBeforeAnyArchiveAndPostEventRequiresFreshConfirmations() throws Exception {
        Scene s=scene(); Fixture f=s.f(); marketPublish(f);
        JsonNode proposal=propose(f,s.site(),0,true);
        String ref=proposal.path("publicationRef").asText();
        decidePublication(f,ref,1,"PUBLISH",422);
        call("POST",pub(ref,"merchant-confirmations"),f.adminA(),cmd(1),403);
        call("POST",pub(ref,"merchant-confirmations"),f.otherMerchant(),cmd(1),404);
        db.update("UPDATE merchant SET registration_status_code='IDENTITY_OWNERSHIP_DISPUTED' WHERE merchant_id=?",f.merchantId());
        call("POST",pub(ref,"merchant-confirmations"),f.merchant(),cmd(1),422);
        db.update("UPDATE merchant SET registration_status_code='REGISTRATION_COMPLETED' WHERE merchant_id=?",f.merchantId());
        call("POST",pub(ref,"merchant-confirmations"),f.merchant(),cmd(1),200);
        decidePublication(f,ref,2,"PUBLISH",200);
        JsonNode active=publicList(f);
        assertEquals(1,active.path("total").asInt());
        assertEquals(Set.of("publicationRef","marketRef","merchantDisplayName","boothDisplayName","demoDataFlag","periodCode"),names(active.path("records").get(0)));
        assertTrue(call("GET","/public/markets/"+f.marketA(),null,null,200).path("venueSummary").isTextual());
        end(f,"fact-end");
        assertEquals(0,publicList(f).path("total").asInt());
        assertTrue(call("GET","/public/markets/"+f.marketA(),null,null,200).path("venueSummary").isNull());
        assertEquals("PROCESSING",call("GET",close(f,"completion"),f.adminA(),null,200).path("stateCode").asText());
        assertEquals("ENDED_OFFLINE",call("GET","/onsite-participations/"+s.site()+"/publication",f.adminA(),null,200).path("stateCode").asText());
        decidePublication(f,ref,3,"PUBLISH",422);
        JsonNode post=propose(f,s.site(),3,true);
        assertEquals("POST_EVENT",post.path("periodCode").asText()); assertFalse(post.path("merchantConfirmed").asBoolean());
        decidePublication(f,ref,4,"PUBLISH",422);
        call("POST",pub(ref,"merchant-confirmations"),f.merchant(),cmd(2),409);
        call("POST",pub(ref,"merchant-confirmations"),f.merchant(),cmd(4),200);
        decidePublication(f,ref,5,"PUBLISH",200);
        assertEquals("POST_EVENT",publicList(f).path("records").get(0).path("periodCode").asText());
        assertEquals(6,call("GET",pub(ref,"history")+"?pageNum=1&pageSize=2",f.adminA(),null,200).path("total").asInt());
        call("GET",pub(ref,"history"),f.adminB(),null,404);
        call("GET",pub(ref,"history"),f.platformAdmin(),null,403);
        decidePublication(f,ref,6,"WITHDRAW",200); assertEquals(0,publicList(f).path("total").asInt());
        System.out.println("T119_TCP activePublication=true immediateContraction=true freshPostEventConfirmations=true market="+f.marketA());
    }
    @Test void boothOnlyPublicationNeedsAdministratorButNoMerchantFieldsAndTerminationContractsIt() throws Exception {
        Scene s=scene(); Fixture f=s.f(); marketPublish(f);
        JsonNode p=propose(f,s.site(),0,false); String ref=p.path("publicationRef").asText();
        call("POST",pub(ref,"decisions"),f.reviewerA(),Map.of("expectedVersion",1,"actionCode","PUBLISH","reasonSummary","工作人员不能代管理员公开"),403);
        decidePublication(f,ref,1,"PUBLISH",200); assertEquals(1,publicList(f).path("total").asInt());
        end(f,"terminate"); assertEquals(0,publicList(f).path("total").asInt());
        p=propose(f,s.site(),2,false); decidePublication(f,ref,p.path("version").asLong(),"PUBLISH",200);
        assertEquals(1,publicList(f).path("total").asInt());
    }
    @Test void closeoutSerializesConcurrentFinalsAndReplaysWithoutDuplicateHistory() throws Exception {
        Scene s=scene(); Fixture f=s.f(); end(f,"fact-end");
        String idem=key(); assertEquals(200,raw("POST",close(f,"end-checks"),f.adminA(),cmd(0),idem).statusCode());
        HttpResponse<String> replay=raw("POST",close(f,"end-checks"),f.adminA(),cmd(0),idem);
        assertEquals(200,replay.statusCode()); assertEquals("true",replay.headers().firstValue("Idempotency-Replayed").orElse(null));
        assertEquals(1,count("SELECT COUNT(*) FROM market_end_check WHERE market_id=(SELECT market_id FROM food_market WHERE market_ref=?)",f.marketA()));
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->raw("POST",close(f,"normal-completions"),f.adminA(),cmd(1),key()).statusCode());
            var b=pool.submit(()->raw("POST",close(f,"normal-completions"),f.adminA(),cmd(1),key()).statusCode());
            List<Integer> statuses=new ArrayList<>(List.of(a.get(),b.get())); statuses.sort(Integer::compareTo); assertEquals(List.of(200,409),statuses);
        } finally { pool.shutdown(); }
        assertEquals(2,count("SELECT COUNT(*) FROM market_end_check WHERE market_id=(SELECT market_id FROM food_market WHERE market_ref=?)",f.marketA()));
    }
    @Test void auditFailureRollsBackCheckSnapshotAndRequiredTodo() throws Exception {
        Scene s=scene(); Fixture f=s.f(); end(f,"fact-end");
        doThrow(ApiExceptions.dependencyUnavailable()).when(audit).record(argThat(e->e!=null && e.actionCode().equals("MARKET_END_CHECKING") && e.marketId().equals(f.marketAId())));
        try { call("POST",close(f,"end-checks"),f.adminA(),cmd(0),503); }
        finally { reset(audit); }
        assertEquals(0,count("SELECT COUNT(*) FROM market_closeout WHERE market_id=(SELECT market_id FROM food_market WHERE market_ref=?)",f.marketA()));
        assertEquals(0,count("SELECT COUNT(*) FROM market_end_check WHERE market_id=(SELECT market_id FROM food_market WHERE market_ref=?)",f.marketA()));
        assertEquals(0,count("SELECT COUNT(*) FROM todo_item WHERE market_id=? AND todo_type_code='MARKET_CLOSEOUT_REVIEW'",f.marketAId()));
    }
    @Test void finalResultRechecksFactsResolvedAfterTheEarlierCheck() throws Exception {
        Scene s=scene(); Fixture f=s.f(); attend(f.reviewerA(),s.site(),"NORMAL");
        JsonNode inspection=inspect(f.reviewerA(),s.site(),"ABNORMAL"); policy(f);
        String rect=issue(f,s.site(),inspection.path("inspectionRef").asText(),false).path("rectificationRef").asText();
        end(f,"fact-end");
        assertEquals(1,total(call("POST",close(f,"end-checks"),f.adminA(),cmd(0),200)));
        caseCommand(f.merchant(),rect,"submissions",Map.of("explanation","T119 首次检查后人工解决","fileRefs",List.of()));
        caseCommand(f.reviewerA(),rect,"reviews",Map.of("conclusionCode","CLOSE","reasonSummary","形成最终结果前事实已解决"));
        JsonNode done=call("POST",close(f,"normal-completions"),f.adminA(),cmd(1),200);
        assertEquals(0,total(done)); assertEquals("NORMAL_COMPLETED",done.path("stateCode").asText());
        assertEquals(1,call("GET",close(f,"end-checks"),f.adminA(),null,200).path("records").get(1).path("openRectifications").asInt());
    }
    @Test void postCommitNoticeFailureDoesNotUndoTheCompletionFact() throws Exception {
        Scene s=scene(); Fixture f=s.f(); end(f,"fact-end");
        call("POST",close(f,"end-checks"),f.adminA(),cmd(0),200);
        doThrow(ApiExceptions.dependencyUnavailable()).when(notice).createPostCommitNotification(argThat(c->c!=null && c.recipientAccountId().equals(f.adminA().id()) && c.sourceEventKey().startsWith("CLOSEOUT:")));
        try {
            assertEquals("NORMAL_COMPLETED",call("POST",close(f,"normal-completions"),f.adminA(),cmd(1),200).path("stateCode").asText());
            assertEquals("NORMAL_COMPLETED",call("GET",close(f,"completion"),f.adminA(),null,200).path("stateCode").asText());
        } finally { reset(notice); }
    }
    private Set<String> names(JsonNode n) { Set<String> names=new HashSet<>(); n.fieldNames().forEachRemaining(names::add); return names; }
    private JsonNode publicList(Fixture f) throws Exception { return call("GET","/public/markets/"+f.marketA()+"/participations?pageNum=1&pageSize=10",null,null,200); }
    private String close(Fixture f,String command) { return "/markets/"+f.marketA()+"/"+command; }
    private String pub(String ref,String command) { return "/participation-publications/"+ref+"/"+command; }
    private Map<String,Object> cmd(long version) { return Map.of("expectedVersion",version,"reasonSummary","T119 主办方显式人工核对"); }
    private int total(JsonNode result) { JsonNode c=result.path("latestCheck"); return c.path("openRectifications").asInt()+c.path("unhandledInspections").asInt()+c.path("pendingAttendance").asInt(); }
    private void assertMinimal(Fixture f,int rect,int inspection,int attendance) throws Exception {
        JsonNode c=call("POST",close(f,"end-checks"),f.adminA(),cmd(0),200).path("latestCheck");
        assertEquals(rect,c.path("openRectifications").asInt()); assertEquals(inspection,c.path("unhandledInspections").asInt()); assertEquals(attendance,c.path("pendingAttendance").asInt());
        call("POST",close(f,"normal-completions"),f.adminA(),cmd(1),422);
        assertEquals("MINIMAL_ARCHIVED",call("POST",close(f,"minimal-archives"),f.adminA(),cmd(1),200).path("stateCode").asText());
    }
    @Test void publicationStateMachineProtectsExplicitProposalsWithdrawalsAndPeriod() throws Exception {
        Scene s=scene(); Fixture f=s.f(); marketPublish(f); grantPublicationConsent(s);
        JsonNode batch=call("POST","/markets/"+f.marketA()+"/publications/batch-publish",f.adminA(),Map.of("onsiteRefs",List.of(s.site()),"basisSummary","已有有效报名授权"),200);
        String ref=batch.path("publications").get(0).path("publicationRef").asText();
        long v=batch.path("publications").get(0).path("version").asLong();
        assertPublicationBlocked(s,f.adminA(),"/onsite-participations/"+s.site()+"/publication-proposals",
                Map.of("expectedVersion",v,"boothDisplayName","不得静默替换","basisSummary","同阶段仍在公开"));
        decidePublication(f,ref,v,"WITHDRAW",200); v++;
        assertFalse(call("GET","/onsite-participations/"+s.site()+"/publication",f.adminA(),null,200).path("merchantConfirmed").asBoolean());
        assertPublicationBlocked(s,f.adminA(),pub(ref,"decisions"),Map.of("expectedVersion",v,"actionCode","WITHDRAW","reasonSummary","不可重复撤回"));
        assertPublicationBlocked(s,f.adminA(),"/markets/"+f.marketA()+"/publications/batch-publish",Map.of("onsiteRefs",List.of(s.site()),"basisSummary","不得覆盖人工撤回"));
        JsonNode proposed=propose(f,s.site(),v,false); v=proposed.path("version").asLong();
        decidePublication(f,ref,v,"PUBLISH",200); v++;
        end(f,"fact-end");
        assertPublicationBlocked(s,f.adminA(),pub(ref,"decisions"),Map.of("expectedVersion",v,"actionCode","WITHDRAW","reasonSummary","跨期对象不得再撤回"));
        assertPublicationBlocked(s,f.merchant(),pub(ref,"merchant-withdrawals"),cmd(v));
        db.update("UPDATE food_market SET lifecycle_status='CANCELED' WHERE market_id=?",f.marketAId());
        assertPublicationBlocked(s,f.adminA(),pub(ref,"decisions"),Map.of("expectedVersion",v,"actionCode","WITHDRAW","reasonSummary","已取消对象不得再撤回"));
        Scene manual=scene(); marketPublish(manual.f()); grantPublicationConsent(manual);
        propose(manual.f(),manual.site(),0,false);
        assertPublicationBlocked(manual,manual.f().adminA(),"/markets/"+manual.f().marketA()+"/publications/batch-publish",Map.of("onsiteRefs",List.of(manual.site()),"basisSummary","不得覆盖手工待确认提案"));
    }

    private void grantPublicationConsent(Scene s) {
        db.update("""
                INSERT INTO activity_application_publication_consent
                  (application_id,consent_granted,allow_merchant_name,allow_booth_name,authorized_merchant_display_name,
                   purpose_summary,active_period_scope_summary,post_event_scope_summary,consented_at,updated_at,version)
                SELECT application_id,1,1,1,'T159 虚构商户','T159 测试授权','T159 活动期','T159 活动后另行确认',?,?,0
                FROM onsite_participation WHERE onsite_ref=?
                ON DUPLICATE KEY UPDATE consent_granted=1,allow_merchant_name=1,allow_booth_name=1,
                  authorized_merchant_display_name='T159 虚构商户',withdrawn_at=NULL,withdraw_reason=NULL
                """,now(),now(),s.site());
    }
    private Map<String,Object> publicationSnapshot(Scene s) {
        return Map.of("publication",db.queryForList("SELECT publication_ref,period_code,state_code,merchant_confirmed,consent_source_code,merchant_display_name,booth_display_name,basis_summary,version FROM participation_publication WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",s.site()),
                "history",count("SELECT COUNT(*) FROM participation_publication_history h JOIN participation_publication p ON p.publication_id=h.publication_id WHERE p.onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",s.site()),
                "consent",db.queryForList("SELECT consent_granted,withdrawn_at,version FROM activity_application_publication_consent WHERE application_id=(SELECT application_id FROM onsite_participation WHERE onsite_ref=?)",s.site()),
                "audit",count("SELECT COUNT(*) FROM audit_log WHERE market_id=?",s.f().marketAId()));
    }
    private void assertPublicationBlocked(Scene s,Actor actor,String path,Object body) throws Exception {
        Map<String,Object> before=publicationSnapshot(s);
        HttpResponse<String> response=raw("POST",path,actor,body,key());
        assertEquals(422,response.statusCode(),response.body()); assertEquals(422042,json.readTree(response.body()).path("code").asInt());
        assertEquals(before,publicationSnapshot(s));
    }
    private void assertFrozenRectification(Fixture f,String site,String inspection,String rect) throws Exception {
        long siteVersion=siteGet(f.reviewerA(),site).path("version").asLong();
        long rectVersion=call("GET","/rectifications/"+rect,f.merchant(),null,200).path("version").asLong();
        Map<String,Object> before=Map.of("site",db.queryForMap("SELECT version,allocation_status,attendance_status FROM onsite_participation WHERE onsite_ref=?",site),
                "case",db.queryForMap("SELECT version,state_code,latest_submission_ref,latest_review_ref,due_at FROM onsite_rectification WHERE rectification_ref=?",rect),
                "facts",count("SELECT COUNT(*) FROM onsite_fact WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",site),
                "policy",db.queryForList("SELECT version,deadline_limit_at FROM onsite_deadline_policy WHERE market_id=?",f.marketAId()),
                "audit",count("SELECT COUNT(*) FROM audit_log WHERE market_id=?",f.marketAId()));
        List<String> paths=List.of("/inspections/"+inspection+"/rectifications","/rectifications/"+rect+"/submissions","/rectifications/"+rect+"/reviews","/rectifications/"+rect+"/deadline-updates","/rectifications/"+rect+"/due-reminders");
        List<Actor> actors=List.of(f.reviewerA(),f.merchant(),f.reviewerA(),f.reviewerA(),f.reviewerA());
        List<Object> bodies=List.of(Map.of("expectedVersion",siteVersion,"requirementSummary","冻结后不得新建","evidenceRequired",false,"dueAt",now().plusMinutes(10).toString()),
                Map.of("expectedVersion",rectVersion,"explanation","冻结后不得提交","fileRefs",List.of()),
                Map.of("expectedVersion",rectVersion,"conclusionCode","CLOSE","reasonSummary","冻结后不得复查"),
                Map.of("expectedVersion",rectVersion,"dueAt",now().plusMinutes(10).toString(),"reasonSummary","冻结后不得改期限"),Map.of("note","冻结后不得催办"));
        for(int i=0;i<paths.size();i++) {
            HttpResponse<String> response=raw("POST",paths.get(i),actors.get(i),bodies.get(i),key());
            assertEquals(422,response.statusCode(),response.body()); assertEquals(422035,json.readTree(response.body()).path("code").asInt());
        }
        assertEquals(before,Map.of("site",db.queryForMap("SELECT version,allocation_status,attendance_status FROM onsite_participation WHERE onsite_ref=?",site),
                "case",db.queryForMap("SELECT version,state_code,latest_submission_ref,latest_review_ref,due_at FROM onsite_rectification WHERE rectification_ref=?",rect),
                "facts",count("SELECT COUNT(*) FROM onsite_fact WHERE onsite_id=(SELECT onsite_id FROM onsite_participation WHERE onsite_ref=?)",site),
                "policy",db.queryForList("SELECT version,deadline_limit_at FROM onsite_deadline_policy WHERE market_id=?",f.marketAId()),
                "audit",count("SELECT COUNT(*) FROM audit_log WHERE market_id=?",f.marketAId())));
    }

    private void end(Fixture f,String action) throws Exception {
        JsonNode m=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        call("POST",close(f,action),f.adminA(),Map.of("expectedVersion",m.path("marketVersion").asLong(),"reason","T119 现场事实结束，不等待归档"),200);
    }
    private void marketPublish(Fixture f) throws Exception {
        JsonNode m=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        call("POST",close(f,"publication"),f.adminA(),Map.of("expectedVersion",m.path("marketVersion").asLong(),"action","PUBLISH","reason","T119 公开虚构活动最小信息"),200);
    }
    private JsonNode propose(Fixture f,String site,long version,boolean merchant) throws Exception {
        Map<String,Object> body=new HashMap<>(); body.put("expectedVersion",version); body.put("basisSummary","T119 本阶段主办方逐对象确认公开依据，仅虚构展示");
        body.put("boothDisplayName","T119 虚构公开摊位"); if(merchant) body.put("merchantDisplayName","T119 虚构公开商户");
        return call("POST","/onsite-participations/"+site+"/publication-proposals",f.adminA(),body,200);
    }
    private void decidePublication(Fixture f,String ref,long version,String action,int status) throws Exception {
        call("POST",pub(ref,"decisions"),f.adminA(),Map.of("expectedVersion",version,"actionCode",action,"reasonSummary","T119 管理员重新确认本阶段公开依据"),status);
    }
    private Scene scene() throws Exception {
        Fixture f=fixture(false); String app=allowedApplication(f), booth=booth(f);
        JsonNode onsite=call("POST","/activity-applications/"+app+"/booth-allocations",f.reviewerA(),allocation(0,booth),200);
        JsonNode market=call("GET","/markets/"+f.marketA(),f.adminA(),null,200);
        for(String step:List.of("application-stop","ready-to-start","start")) {
            market=call("POST","/markets/"+f.marketA()+"/"+step,f.adminA(),Map.of("expectedVersion",market.path("marketVersion").asLong(),"reason","T119 虚构活动现场验证"),200);
        }
        assertFalse(onsite.path("currentAllocation").isNull()); return new Scene(f,app,onsite.path("onsiteRef").asText());
    }
    private record Scene(Fixture f,String app,String site) { }
    private String allowedApplication(Fixture f) throws Exception { String ref=ready(f); decide(f,ref,f.reviewerA(),"ALLOW",200); return ref; }
    private String booth(Fixture f) throws Exception { return call("POST","/markets/"+f.marketA()+"/booths",f.adminA(),Map.of("code","T119-"+key().substring(0,8),"label","T119 虚构摊位"),201).path("boothRef").asText(); }
    private Map<String,Object> allocation(long v,String booth) { return Map.of("expectedVersion",v,"boothRef",booth,"reasonSummary","T119 获准后分配，严禁先占位"); }
    private JsonNode siteGet(Actor actor,String site) throws Exception { return call("GET","/onsite-participations/"+site,actor,null,200); }
    private JsonNode siteCommand(Actor actor,String site,String command,Map<String,Object> extra) throws Exception { Map<String,Object> body=new HashMap<>(extra); body.put("expectedVersion",siteGet(actor,site).path("version").asLong()); return call("POST","/onsite-participations/"+site+"/"+command,actor,body,command.equals("inspections")?201:200); }
    private JsonNode caseCommand(Actor actor,String ref,String command,Map<String,Object> extra) throws Exception { Map<String,Object> body=new HashMap<>(extra); body.put("expectedVersion",call("GET","/rectifications/"+ref,actor,null,200).path("version").asLong()); return call("POST","/rectifications/"+ref+"/"+command,actor,body,200); }
    private Map<String,Object> attendanceBody(long v,String kind) { return Map.of("expectedVersion",v,"kindCode",kind,"occurredAt",now().minusSeconds(1).toString(),"basisSummary","T119 依据主办方最近名单记录虚构到场事实，待核对事实不放行经营"); }
    private JsonNode attend(Actor actor,String site,String kind) throws Exception { return call("POST","/onsite-participations/"+site+"/attendance",actor,attendanceBody(siteGet(actor,site).path("version").asLong(),kind),200); }
    private Map<String,Object> inspectionBody(long v,String outcome) { return Map.of("expectedVersion",v,"outcomeCode",outcome,"factsSummary","T119 虚构现场客观事实，不作法律定性","occurredAt",now().minusSeconds(1).toString(),"fileRefs",List.of()); }
    private JsonNode inspect(Actor actor,String site,String outcome) throws Exception { return call("POST","/onsite-participations/"+site+"/inspections",actor,inspectionBody(siteGet(actor,site).path("version").asLong(),outcome),201); }
    private void policy(Fixture f) throws Exception { call("POST","/markets/"+f.marketA()+"/onsite-deadline-policy",f.adminA(),Map.of("expectedVersion",0,"deadlineLimitAt",now().plusDays(1).toString(),"reasonSummary","T119 管理员明确本场整改最晚处理边界，无统一默认期限"),200); }
    private JsonNode issue(Fixture f,String site,String inspection,boolean evidence) throws Exception { return call("POST","/inspections/"+inspection+"/rectifications",f.reviewerA(),Map.of("expectedVersion",siteGet(f.reviewerA(),site).path("version").asLong(),"requirementSummary","T119 虚构问题整改要求；必要证据缺失不得关闭","evidenceRequired",evidence,"dueAt",now().plusHours(1).toString()),201); }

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
    private Map<String,Object> command(long version) { return Map.of("expectedVersion",version,"reasonSummary","T119 虚构事实人工处理"); }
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
        db.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,registration_completed_at,created_at,updated_at,version) VALUES (?,?,?,?,?,'REGISTRATION_COMPLETED',?,?,?,0)",merchantRef,merchant.id(),stall?"FOOD_STALL":"FIXED_FOOD_MERCHANT","T119 虚构商户",Sha256.hex(key()),now,now,now);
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
        db.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,'ACTIVE',?,?)",ref,"t119_"+key(),"test-only-not-used-for-login",now,now);
        long id=id("SELECT account_id FROM user_account WHERE account_ref=?",ref);
        db.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) SELECT ?,role_id,?,? FROM business_role WHERE role_code=?",id,now,now,role);
        db.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",ref("jti"),family,Sha256.hex(key()),id,now,now.plusDays(1),now,now);
        return new Actor(id,ref,family);
    }
    private long organization(String ref,Actor actor) {
        LocalDateTime now=now(); db.update("INSERT INTO organizer(organizer_ref,display_name,created_by_account_id,version,created_at,updated_at) VALUES(?,?,?,0,?,?)",ref,"T119 虚构组织",actor.id(),now,now);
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
        db.update("INSERT INTO food_market (market_ref,organizer_id,display_name,created_by_account_id,version,created_at,updated_at,category_code,region_code,venue_summary,planned_start_at,planned_end_at,lifecycle_status,application_status,public_status,demo_data_flag) VALUES (?,?,?,?,0,?,?,?,?,?,?,?,'CREATED_NOT_OPEN','OPEN','UNPUBLISHED',1)",ref,org,"T119 虚构市集",admin.id(),now,now,"FOOD_MARKET","330703","虚构活动地点",now.plusDays(1),now.plusDays(2));
        db.update("INSERT INTO food_market_application_policy(policy_ref,market_id,condition_codes,material_category_codes,policy_version,updated_by_account_id,updated_at) VALUES(?,(SELECT rp.market_id FROM food_market rp WHERE rp.market_ref=?),'[\"FOOD_SAFETY\"]','[\"MAT-ACT-001\",\"MAT-ACT-002\",\"MAT-ACT-003\"]',0,(SELECT rp.account_id FROM user_account rp WHERE rp.account_ref=?),?)",ref("pol"),ref,admin.ref(),now);
        return id("SELECT market_id FROM food_market WHERE market_ref=?",ref);
    }
    private void authorize(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusMinutes(1);
        db.update("INSERT INTO market_authorization (authorization_ref,organizer_id,market_id,organizer_member_id,authorization_scope_code,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,'APPLICATION_REVIEW_ASSIST',?,1,0,?,?,?)",ref("authz"),org,market,member,now,actor.id(),now,now);
    }
    private void assign(long market,long org,long member,Actor actor) {
        LocalDateTime now=now().minusSeconds(1);
        db.update("INSERT INTO activity_reviewer_assignment (assignment_ref,organizer_id,market_id,organizer_member_id,assigned_at,is_current,version,assigned_by_account_id,change_reason,created_at,updated_at) VALUES (?,?,?,?,?,1,0,?,?,?,?)",ref("asg"),org,market,member,now,actor.id(),"T119 虚构逐场责任指定",now,now);
    }
    private void summary(long qualification,Actor owner,Actor reviewer,String code,String field,String value) {
        String ref=ref("mat"); LocalDateTime now=now();
        db.update("INSERT INTO merchant_certification_material(material_ref,certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,manually_confirmed_at,manually_confirmed_by_account_id,created_at,updated_at,version) VALUES(?,?,?,1,'REQUIRED','ACCEPTED',?,?,?,?,?,?,0)",ref,qualification,code,owner.id(),now,now,reviewer.id(),now,now);
        long id=id("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?",ref);
        db.update("INSERT INTO merchant_material_structured_field (merchant_material_id,field_code,field_value_summary,manually_confirmed,corrected_by_account_id,corrected_at,created_at,updated_at) VALUES (?,?,?,1,?,?,?,?)",id,field,value,reviewer.id(),now,now,now);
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
