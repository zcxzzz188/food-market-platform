package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.zcx.common.api.Result;
import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.dto.market.GrantAuthorizationRequest;
import com.zcx.domain.dto.market.AssignReviewerRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationInvalidationRequest;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.market.MarketPublicationRequest;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.identity.AccountGovernanceService;
import com.zcx.service.identity.AuthenticationService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.organization.OrganizerMemberService;
import com.zcx.service.organization.OrganizerCertificationService;
import com.zcx.service.market.MarketAuthorizationService;
import com.zcx.service.market.ReviewerAssignmentService;
import com.zcx.service.market.MarketLifecycleService;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.closeout.MarketCloseoutService;
import com.zcx.service.onsite.OnsiteService;
import com.zcx.domain.dto.onsite.OnsiteRequests;
import com.zcx.domain.dto.closeout.CloseoutRequests;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import static org.junit.jupiter.api.Assertions.*;

/** 使用既有隔离库与真实 HTTP；测试桥只暴露内部账号钩子，不进入生产包。 */
@ActiveProfiles({"it","revocation-test"})
@Import(RevocationCascadeMySqlIT.ProbeConfig.class)
class RevocationCascadeMySqlIT extends Slice4RuntimeMySqlIT {
    @Autowired AccountGovernanceService governance;
    @Autowired AuthenticationService authentication;
    @Autowired UserAccountMapper accounts;
    @Autowired PasswordEncoder passwords;
    @Autowired TodoService todos;
    @Autowired NoticeService notices;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired OrganizerMemberService members;
    @Autowired MarketAuthorizationService authorizations;
    @Autowired ReviewerAssignmentService reviewers;
    @Autowired MarketLifecycleService markets;
    @Autowired OrganizerCertificationService organizations;
    @Autowired MerchantCertificationService certifications;
    @Autowired MarketCloseoutService closeout;
    @Autowired OnsiteService onsite;
    private final HttpClient client=HttpClient.newHttpClient();
    private static final String PASSWORD="T163-Only-Test#123";
    @org.junit.jupiter.api.BeforeAll
    void resetIsolatedFixtureData() { resetBusinessTables(db); }
    record Scene(Object host,Object raw,Object f,String site) { }
    record Session(String access,String refresh,String csrf) { }
    @TestConfiguration static class ProbeConfig {
        @Bean AccessBridge accessBridge(AccountGovernanceService service) { return new AccessBridge(service); }
    }
    @org.springframework.boot.test.context.TestComponent
    @RestController @Profile("revocation-test") static class AccessBridge {
        private final AccountGovernanceService service;
        AccessBridge(AccountGovernanceService service) { this.service=service; }
        @PostMapping("/api/v1/test/account-access")
        Result<String> revoke(@AuthenticationPrincipal SecurityPrincipal actor,@RequestBody Map<String,String> body,
                              @RequestHeader("Idempotency-Key") String key) {
            var result="DISABLE".equals(body.get("action"))
                    ?service.disableAccount(actor,body.get("accountRef"),"T163 内部受控停用",key)
                    :service.revokeRole(actor,body.get("accountRef"),body.get("roleCode"),"T163 内部受控撤权",key);
            return Result.success(result.data());
        }
    }
    static <T> T invoke(Object target,String method,Object... args) { return ReflectionTestUtils.invokeMethod(target,method,args); }
    static Object value(Object target,String name) { return invoke(target,name); }
    static String str(Object target,String name) { return (String)value(target,name); }
    static long num(Object target,String name) { return ((Number)value(target,name)).longValue(); }
    static LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
    static String key() { return UUID.randomUUID().toString().replace("-",""); }
    Scene scene(boolean publication) {
        Object host=this;
        if(publication) {
            host=new Slice5RuntimeMySqlIT();
            for(String field:List.of("db","json","jwt","port")) {
                ReflectionTestUtils.setField(host,field,ReflectionTestUtils.getField(this,field));
            }
        }
        Object s=invoke(host,"scene");
        assertEquals("food_market_platform_test",db.queryForObject("SELECT DATABASE()",String.class));
        Scene result=new Scene(host,s,value(s,"f"),str(s,"site"));
        db.update("UPDATE organizer SET cert_process_kind='FIRST',cert_process_status='CLOSED' WHERE organizer_id=?",org(result));
        return result;
    }
    Object actor(Scene s,String name) { return value(s.f(),name); }
    SecurityPrincipal principal(Object actor) { return new SecurityPrincipal(num(actor,"id"),str(actor,"ref"),str(actor,"family")); }
    String market(Scene s) { return str(s.f(),"marketA"); }
    long org(Scene s) { return num(s.f(),"orgAId"); }
    JsonNode call(Scene s,String method,String path,Object actor,Object body,int expected) {
        return invoke(s.host(),"call",method,path,actor,body,expected);
    }
    HttpResponse<String> raw(Scene s,String path,Object actor,Object body,String requestKey) {
        return invoke(s.host(),"raw","POST",path,actor,body,requestKey);
    }
    long count(String sql,Object... args) { return db.queryForObject(sql,Long.class,args); }
    String member(Scene s) { return db.queryForObject("SELECT member_ref FROM organizer_member WHERE organizer_id=? AND account_id=? AND is_current=1",String.class,org(s),num(actor(s,"reviewerA"),"id")); }
    String memberPath(Scene s,String ref) { return "/organizers/"+str(s.f(),"orgA")+"/members/"+ref+"/revoke"; }
    Map<String,Object> revokeBody(long version) { return Map.of("expectedVersion",version,"reason","T163 受控撤权"); }
    void seedDuty(Scene s,String type,Long market) {
        todos.createRequired(new TodoService.TodoCommand(num(actor(s,"reviewerA"),"id"),org(s),market,
                "T163:"+key(),type,"T163 撤权待交接","虚构责任",now().plusHours(1)));
    }
    String authorization(Scene s,String scope) {
        return db.queryForObject("SELECT authorization_ref FROM market_authorization WHERE market_id=? AND organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?) AND authorization_scope_code=? AND is_current=1",String.class,num(s.f(),"marketAId"),member(s),scope);
    }
    Map<String,String> accessBody(Scene s,String action) {
        return Map.of("accountRef",str(actor(s,"reviewerA"),"ref"),"roleCode","ORGANIZER_STAFF","action",action);
    }
    void evidence(String label,HttpResponse<String> response) {
        System.out.println("T163_EVIDENCE "+label+" status="+response.statusCode()+" requestId="+response.headers().firstValue("X-Request-Id").orElse("missing")+" body="+response.body());
    }
    void publish(Scene s) { invoke(s.host(),"marketPublish",s.f()); }
    String publication(Scene s) {
        JsonNode p=invoke(s.host(),"propose",s.f(),s.site(),0L,false);
        invoke(s.host(),"decidePublication",s.f(),p.path("publicationRef").asText(),1L,"PUBLISH",200);
        return p.path("publicationRef").asText();
    }
    JsonNode publicRows(Scene s) { return call(s,"GET","/public/markets/"+market(s)+"/participations",null,null,200); }
    void invalidateOrganizer(Scene s) {
        String requestKey=key();
        var body=Map.of("expectedVersion",db.queryForObject("SELECT cert_version FROM organizer WHERE organizer_id=?",Long.class,org(s)),"reasonCode","INVALIDATED","reason","T163 组织失效");
        HttpResponse<String> response=raw(s,"/organizers/"+str(s.f(),"orgA")+"/certification/invalidation",actor(s,"platformAdmin"),
                body,requestKey);
        assertEquals(200,response.statusCode(),response.body()); evidence("organization-invalidated",response);
        long history=count("SELECT COUNT(*) FROM organizer_certification_history WHERE organizer_id=?",org(s));
        assertEquals(200,raw(s,"/organizers/"+str(s.f(),"orgA")+"/certification/invalidation",actor(s,"platformAdmin"),body,requestKey).statusCode());
        assertEquals(history,count("SELECT COUNT(*) FROM organizer_certification_history WHERE organizer_id=?",org(s)));
    }
    void setCertification(Scene s,boolean subject,boolean valid) {
        long merchant=num(s.f(),"merchantId");
        long id=db.queryForObject("SELECT certification_id FROM merchant_certification WHERE merchant_id=? AND cert_kind_code=? AND current_marker=1",Long.class,merchant,subject?"SUBJECT":"QUALIFICATION");
        String old=db.queryForObject("SELECT current_effect_status_code FROM merchant_certification WHERE certification_id=?",String.class,id);
        db.update("UPDATE merchant_certification SET current_effect_status_code=?,decision_code=IF(?,'APPROVED',decision_code),invalidation_reason_code=IF(?,NULL,invalidation_reason_code),version=version+1 WHERE certification_id=?",valid?"APPROVED_VALID":"INVALIDATED",valid,valid,id);
        db.update("INSERT INTO merchant_certification_state_transition(certification_id,state_dimension_code,from_state_code,to_state_code,reason_code,actor_account_id,occurred_at) VALUES (?,'EFFECTIVENESS',?,?,'T163_RECOVERY_FIXTURE',?,?)",id,old,valid?"APPROVED_VALID":"INVALIDATED",num(actor(s,"platformReviewer"),"id"),now());
    }
    String prepareReview(Scene s,boolean subject) {
        String ref=db.queryForObject("SELECT certification_ref FROM merchant_certification WHERE merchant_id=? AND cert_kind_code=? AND current_marker=1",String.class,num(s.f(),"merchantId"),subject?"SUBJECT":"QUALIFICATION");
        db.update("UPDATE merchant_certification SET process_kind_code='NORMAL_UPDATE',origin_process_kind_code='NORMAL_UPDATE',process_status_code='IN_REVIEW' WHERE certification_ref=?",ref);
        todos.createRequired(new TodoService.TodoCommand(num(actor(s,"platformReviewer"),"id"),null,null,
                "MERCHANT_CERTIFICATION:REVIEW:"+ref,subject?"SUBJECT_CERTIFICATION_REVIEW":"QUALIFICATION_CERTIFICATION_REVIEW","T163 更新审核","虚构更新前置",null));
        return ref;
    }
    Map<String,Object> reviewBody(String ref) {
        return Map.of("expectedVersion",db.queryForObject("SELECT version FROM merchant_certification WHERE certification_ref=?",Long.class,ref),
                "conclusionCode","REJECTED","reasonSummary","T163 明确旧依据失效","existingBasisStillValid",false,"invalidationReasonCode","REVOKED");
    }

    @Test void cascadeMemberRevocationTransfersDependenciesAndRejectsOldSession() throws Exception {
        Scene s=scene(false); String ref=member(s); long account=num(actor(s,"reviewerA"),"id");
        Session old=login(s);
        seedDuty(s,"ADMISSION_REVIEW",num(s.f(),"marketAId"));
        String noticeKey="T163_NOTICE:"+key();
        notices.createPostCommitNotification(new NoticeService.NotificationCommand(num(actor(s,"merchant"),"id"),org(s),num(s.f(),"marketAId"),noticeKey,"ADMISSION_REVIEW","T163 跟进","虚构通知",account));
        db.update("UPDATE notification SET followup_status_code='PENDING',owner_account_id=? WHERE source_event_key=?",account,noticeKey);
        long recipient=db.queryForObject("SELECT recipient_account_id FROM notification WHERE source_event_key=?",Long.class,noticeKey);
        long otherBefore=count("SELECT COUNT(*) FROM market_authorization WHERE organizer_id!=? AND is_current=1",org(s));
        String requestKey=key();
        HttpResponse<String> response=raw(s,memberPath(s,ref),actor(s,"adminA"),revokeBody(0),requestKey);
        assertEquals(200,response.statusCode(),response.body()); evidence("member-revoked",response);
        assertEquals(0,count("SELECT COUNT(*) FROM market_authorization ma JOIN organizer_member om ON om.organizer_member_id=ma.organizer_member_id WHERE om.member_ref=? AND ma.is_current=1",ref));
        assertEquals(0,count("SELECT COUNT(*) FROM activity_reviewer_assignment ar JOIN organizer_member om ON om.organizer_member_id=ar.organizer_member_id WHERE om.member_ref=? AND ar.is_current=1",ref));
        assertEquals(0,count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_state_code='PENDING' AND organizer_id=?",account,org(s)));
        assertTrue(count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_state_code='TRANSFERRED'",account)>0);
        assertEquals(0,count("SELECT COUNT(*) FROM auth_refresh_token WHERE account_id=? AND revoked_at IS NULL",account));
        assertEquals(recipient,db.queryForObject("SELECT recipient_account_id FROM notification WHERE source_event_key=?",Long.class,noticeKey));
        assertEquals(num(actor(s,"adminA"),"id"),db.queryForObject("SELECT owner_account_id FROM notification WHERE source_event_key=?",Long.class,noticeKey));
        call(s,"GET","/me/context",actor(s,"reviewerA"),null,401);
        assertEquals(401,send("/auth/refresh",old,null,Map.of()).statusCode());
        assertEquals(otherBefore,count("SELECT COUNT(*) FROM market_authorization WHERE organizer_id!=? AND is_current=1",org(s)));
        long history=count("SELECT COUNT(*) FROM audit_log WHERE action_code='ACCESS_REVOKED_TODO_TRANSFERRED'");
        assertEquals(200,raw(s,memberPath(s,ref),actor(s,"adminA"),revokeBody(0),requestKey).statusCode());
        assertEquals(history,count("SELECT COUNT(*) FROM audit_log WHERE action_code='ACCESS_REVOKED_TODO_TRANSFERRED'"));
        JsonNode restored=call(s,"POST","/organizers/"+str(s.f(),"orgA")+"/members",actor(s,"adminA"),
                Map.of("accountRef",str(actor(s,"reviewerA"),"ref"),"effectiveAt",now().toString()),201);
        assertNotEquals(ref,restored.path("memberRef").asText());
        assertEquals(0,count("SELECT COUNT(*) FROM market_authorization ma JOIN organizer_member om ON om.organizer_member_id=ma.organizer_member_id WHERE om.account_id=? AND ma.is_current=1",account));
        assertEquals(0,count("SELECT COUNT(*) FROM activity_reviewer_assignment ar JOIN organizer_member om ON om.organizer_member_id=ar.organizer_member_id WHERE om.account_id=? AND ar.is_current=1",account));
        assertEquals(401,send("/me/context",null,old.access(),null).statusCode());
    }

    @Test void cascadeSingleAuthorizationKeepsSessionAndOtherMarketAndScope() throws Exception {
        Scene s=scene(false); long account=num(actor(s,"reviewerA"),"id"),market=num(s.f(),"marketAId");
        Session old=login(s);
        seedDuty(s,"ADMISSION_REVIEW",market); seedDuty(s,"ONSITE_MANUAL_REVIEW",market);
        String event="T163_AUTH_NOTICE:"+key();
        notices.createPostCommitNotification(new NoticeService.NotificationCommand(num(actor(s,"merchant"),"id"),org(s),market,event,"ACTIVITY_ADMISSION","T163 审单跟进","虚构通知",account));
        db.update("UPDATE notification SET followup_status_code='PENDING' WHERE source_event_key=?",event);
        String auth=authorization(s,"APPLICATION_REVIEW_ASSIST");
        String requestKey=key();
        HttpResponse<String> response=raw(s,"/markets/"+market(s)+"/authorizations/"+auth+"/revoke",actor(s,"adminA"),revokeBody(0),requestKey);
        assertEquals(200,response.statusCode(),response.body()); evidence("single-authorization-revoked",response);
        call(s,"GET","/me/context",actor(s,"reviewerA"),null,200);
        assertEquals(200,send("/auth/refresh",old,null,Map.of()).statusCode());
        assertEquals(0,count("SELECT COUNT(*) FROM activity_reviewer_assignment WHERE market_id=? AND is_current=1",market));
        assertEquals(1,count("SELECT COUNT(*) FROM activity_reviewer_assignment WHERE market_id=(SELECT market_id FROM food_market WHERE market_ref=?) AND is_current=1",str(s.f(),"marketA2")));
        assertEquals(1,count("SELECT COUNT(*) FROM todo_item WHERE market_id=? AND assignee_account_id=? AND todo_type_code='ONSITE_MANUAL_REVIEW' AND todo_state_code='PENDING'",market,account));
        assertEquals(1,count("SELECT COUNT(*) FROM market_authorization WHERE market_id=? AND authorization_scope_code='ONSITE_OPERATION_ASSIST' AND is_current=1",market));
        assertEquals(num(actor(s,"adminA"),"id"),db.queryForObject("SELECT owner_account_id FROM notification WHERE source_event_key=?",Long.class,event));
        assertEquals(num(actor(s,"merchant"),"id"),db.queryForObject("SELECT recipient_account_id FROM notification WHERE source_event_key=?",Long.class,event));
        long history=count("SELECT COUNT(*) FROM audit_log WHERE action_code='MARKET_AUTHORIZATION_REVOKED' AND target_ref=?",auth);
        assertEquals(200,raw(s,"/markets/"+market(s)+"/authorizations/"+auth+"/revoke",actor(s,"adminA"),revokeBody(0),requestKey).statusCode());
        assertEquals(history,count("SELECT COUNT(*) FROM audit_log WHERE action_code='MARKET_AUTHORIZATION_REVOKED' AND target_ref=?",auth));
    }

    @Test void cascadeControlledRoleAndDisableHooksHaveNoProductionApi() throws Exception {
        for(String action:List.of("REVOKE","DISABLE")) {
            Scene s=scene(false);
            Session old=login(s);
            assertEquals(400,raw(s,"/test/account-access",actor(s,"platformAdmin"),
                    Map.of("accountRef",str(actor(s,"reviewerA"),"ref"),"action","REVOKE"),key()).statusCode());
            assertEquals("ACTIVE",db.queryForObject("SELECT account_status_code FROM user_account WHERE account_id=?",String.class,num(actor(s,"reviewerA"),"id")));
            assertEquals(403,raw(s,"/test/account-access",actor(s,"adminA"),accessBody(s,action),key()).statusCode());
            String requestKey=key();
            HttpResponse<String> response=raw(s,"/test/account-access",actor(s,"platformAdmin"),accessBody(s,action),requestKey);
            assertEquals(200,response.statusCode(),response.body()); evidence("account-"+action,response);
            call(s,"GET","/me/context",actor(s,"reviewerA"),null,401);
            assertEquals(401,send("/auth/refresh",old,null,Map.of()).statusCode());
            assertEquals(0,count("SELECT COUNT(*) FROM organizer_member WHERE account_id=? AND is_current=1",num(actor(s,"reviewerA"),"id")));
            long history=count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?",str(actor(s,"reviewerA"),"ref"));
            assertEquals(200,raw(s,"/test/account-access",actor(s,"platformAdmin"),accessBody(s,action),requestKey).statusCode());
            assertEquals(history,count("SELECT COUNT(*) FROM audit_log WHERE target_ref=?",str(actor(s,"reviewerA"),"ref")));
        }
    }

    @Test void cascadeOrganizationFilteringDoesNotRewriteMarketAndRecoveryDoesNotRepublish() throws Exception {
        Scene s=scene(true); publish(s); publication(s);
        assertEquals(1,publicRows(s).path("total").asInt());
        var before=db.queryForMap("SELECT lifecycle_status,application_status,public_status,version FROM food_market WHERE market_ref=?",market(s));
        invalidateOrganizer(s);
        assertEquals(before,db.queryForMap("SELECT lifecycle_status,application_status,public_status,version FROM food_market WHERE market_ref=?",market(s)));
        call(s,"GET","/public/markets/"+market(s),null,null,404);
        for(JsonNode row:call(s,"GET","/public/markets?pageNum=1&pageSize=100",null,null,200).path("records")) {
            assertNotEquals(market(s),row.path("marketRef").asText());
        }
        call(s,"GET","/me/context",actor(s,"adminA"),null,200);
        loginFor(s,actor(s,"adminA"));
        db.update("UPDATE organizer SET cert_effect_status='APPROVED_VALID',cert_valid_from=UTC_TIMESTAMP(6)-INTERVAL 1 DAY,cert_valid_until=UTC_TIMESTAMP(6)+INTERVAL 1 YEAR,cert_version=cert_version+1 WHERE organizer_id=?",org(s));
        call(s,"GET","/public/markets/"+market(s),null,null,404);
        System.out.println("T163_EVIDENCE organization recovery-keeps-hidden=true market-state-unchanged=true");
    }

    @Test void cascadeMerchantChangesFilterActiveButPreservePublicationIntentAndEndedHistory() throws Exception {
        for(boolean subject:List.of(true,false)) {
            Scene s=scene(true); publish(s); String pub=publication(s),cert=prepareReview(s,subject);
            var before=db.queryForMap("SELECT state_code,merchant_confirmed,version FROM participation_publication WHERE publication_ref=?",pub);
            String requestKey=key(); Map<String,Object> request=reviewBody(cert);
            HttpResponse<String> response=raw(s,"/certification-submissions/"+cert+"/reviews",actor(s,"platformReviewer"),request,requestKey);
            assertEquals(200,response.statusCode(),response.body()); evidence(subject?"subject-invalidated":"qualification-invalidated",response);
            assertEquals(0,publicRows(s).path("total").asInt());
            assertEquals(before,db.queryForMap("SELECT state_code,merchant_confirmed,version FROM participation_publication WHERE publication_ref=?",pub));
            call(s,"GET","/me/context",actor(s,"merchant"),null,200);
            loginFor(s,actor(s,"merchant"));
            long transitions=count("SELECT COUNT(*) FROM merchant_certification_state_transition WHERE certification_id=(SELECT certification_id FROM merchant_certification WHERE certification_ref=?)",cert);
            assertEquals(200,raw(s,"/certification-submissions/"+cert+"/reviews",actor(s,"platformReviewer"),request,requestKey).statusCode());
            assertEquals(transitions,count("SELECT COUNT(*) FROM merchant_certification_state_transition WHERE certification_id=(SELECT certification_id FROM merchant_certification WHERE certification_ref=?)",cert));
            setCertification(s,subject,true);
            db.update("UPDATE merchant_certification SET subject_applicability_gate_code='CLEAR',subject_gate_changed_at=NULL,subject_gate_reason_code=NULL,subject_gate_subject_certification_version=NULL WHERE merchant_id=? AND cert_kind_code='QUALIFICATION'",num(s.f(),"merchantId"));
            assertNotNull(certifications.queryCertificationSummary(principal(actor(s,"merchant")),
                    db.queryForObject("SELECT merchant_ref FROM merchant WHERE merchant_id=?",String.class,num(s.f(),"merchantId"))));
            assertEquals(0,publicRows(s).path("total").asInt());
            String application=str(s.raw(),"app");
            invoke(s.host(),"check",s.f(),application);
            invoke(s.host(),"review",s.f(),application,"MATCH","MATCH","MATCH",actor(s,"reviewerA"),200);
            invoke(s.host(),"decide",s.f(),application,actor(s,"reviewerA"),"ALLOW",200);
            assertEquals(0,publicRows(s).path("total").asInt(),"准入重核不能代替重新公开确认");
            long version=db.queryForObject("SELECT version FROM participation_publication WHERE publication_ref=?",Long.class,pub);
            invoke(s.host(),"decidePublication",s.f(),pub,version,"WITHDRAW",200);
            JsonNode again=invoke(s.host(),"propose",s.f(),s.site(),version+1,false);
            invoke(s.host(),"decidePublication",s.f(),pub,again.path("version").asLong(),"PUBLISH",200);
            assertEquals(1,publicRows(s).path("total").asInt());
        }
        Scene ended=scene(true); publish(ended); invoke(ended.host(),"end",ended.f(),"fact-end");
        JsonNode post=invoke(ended.host(),"propose",ended.f(),ended.site(),0L,false);
        invoke(ended.host(),"decidePublication",ended.f(),post.path("publicationRef").asText(),1L,"PUBLISH",200);
        setCertification(ended,false,false); invalidateOrganizer(ended);
        assertEquals(1,publicRows(ended).path("total").asInt());
        System.out.println("T163_EVIDENCE merchant recovery-keeps-hidden=true POST_EVENT-preserved=true");
    }

    @Test void cascadeFilteringChecksValidityAndQualificationGate() {
        Scene s=scene(true); publish(s); publication(s); long merchant=num(s.f(),"merchantId");
        for(String update:List.of("expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND","effective_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY","subject_applicability_gate_code='SUBJECT_RECHECK_REQUIRED',subject_gate_changed_at=UTC_TIMESTAMP(6),subject_gate_reason_code='MANUAL_RECHECK',subject_gate_subject_certification_version=1")) {
            db.update("UPDATE merchant_certification SET "+update+" WHERE merchant_id=? AND cert_kind_code='QUALIFICATION'",merchant);
            assertEquals(0,publicRows(s).path("total").asInt());
            db.update("UPDATE merchant_certification SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 1 YEAR,effective_at=UTC_TIMESTAMP(6)-INTERVAL 1 DAY,subject_applicability_gate_code='CLEAR',subject_gate_changed_at=NULL,subject_gate_reason_code=NULL,subject_gate_subject_certification_version=NULL WHERE merchant_id=? AND cert_kind_code='QUALIFICATION'",merchant);
        }
        db.update("UPDATE organizer SET cert_valid_until=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE organizer_id=?",org(s));
        call(s,"GET","/public/markets/"+market(s),null,null,404);
    }

    Session login(Scene s) throws Exception {
        return loginFor(s,actor(s,"reviewerA"));
    }
    Session loginFor(Scene s,Object a) throws Exception {
        db.update("UPDATE user_account SET password_hash=? WHERE account_id=?",passwords.encode(PASSWORD),num(a,"id"));
        String login=db.queryForObject("SELECT login_identifier FROM user_account WHERE account_id=?",String.class,num(a,"id"));
        HttpResponse<String> response=send("/auth/login",null,null,Map.of("loginIdentifier",login,"password",PASSWORD));
        assertEquals(200,response.statusCode(),response.body());
        return session(response);
    }
    Session session(HttpResponse<String> response) throws Exception {
        String refresh=null,csrf=null;
        for(String cookie:response.headers().allValues("set-cookie")) {
            String first=cookie.split(";",2)[0];
            if(first.startsWith("refresh_token=")) { refresh=first.substring(14); }
            if(first.startsWith("csrf_token=") && first.length()>11) { csrf=first.substring(11); }
        }
        return new Session(json.readTree(response.body()).path("data").path("accessToken").asText(),refresh,csrf);
    }
    HttpResponse<String> send(String path,Session session,String token,Object body) throws Exception {
        HttpRequest.Builder request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(30));
        if(token!=null) { request.header("Authorization","Bearer "+token); }
        if(session!=null) { request.header("Cookie","refresh_token="+session.refresh()+"; csrf_token="+session.csrf()).header("X-CSRF-Token",session.csrf()); }
        request.header("Idempotency-Key",key());
        if(body!=null) { request.header("Content-Type","application/json"); }
        request.method(body==null?"GET":"POST",body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    void awaitLock(String table) throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<until) {
            if(count("SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID AND l.ENGINE=w.ENGINE WHERE l.OBJECT_SCHEMA=DATABASE() AND l.OBJECT_NAME=?",table)>0) { return; }
            Thread.sleep(20);
        }
        fail("No real MySQL wait observed for "+table);
    }
    <T> T heldRace(Callable<?> first,Callable<T> second,String lockTable) throws Exception {
        return heldRace(first,second,lockTable,()->true);
    }
    <T> T heldRace(Callable<?> first,Callable<T> second,String lockTable,Callable<?> beforeCommit) throws Exception {
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
        var executor=Executors.newFixedThreadPool(2);
        try {
            var held=executor.submit(()->new TransactionTemplate(transactionManager).execute(status->{
                try { first.call(); locked.countDown(); assertTrue(release.await(12,TimeUnit.SECONDS)); beforeCommit.call(); return true; }
                catch(Exception failure) { throw new IllegalStateException(failure); }
            }));
            assertTrue(locked.await(12,TimeUnit.SECONDS));
            var waiting=executor.submit(second);
            try { awaitLock(lockTable); } finally { release.countDown(); }
            assertTrue(held.get(15,TimeUnit.SECONDS));
            T result=waiting.get(15,TimeUnit.SECONDS);
            System.out.println("T163_CONCURRENCY realMysqlWait=true table="+lockTable+" firstCommitted=true secondCompleted=true");
            return result;
        } finally { release.countDown(); executor.shutdownNow(); }
    }

    @Test void cascadeLoginAndRefreshCannotEscapeAccountRevocationInEitherOrder() throws Exception {
        for(String action:List.of("REVOKE","DISABLE")) {
        for(boolean refresh:List.of(false,true)) {
            Scene s=scene(false); Session old=login(s); Object target=actor(s,"reviewerA");
            String login=db.queryForObject("SELECT login_identifier FROM user_account WHERE account_id=?",String.class,num(target,"id"));
            Callable<HttpResponse<String>> issue=()->send(refresh?"/auth/refresh":"/auth/login",refresh?old:null,null,
                    refresh?Map.of():Map.of("loginIdentifier",login,"password",PASSWORD));
            HttpResponse<String> rejected=heldRace(()->"DISABLE".equals(action)
                    ?governance.disableAccount(principal(actor(s,"platformAdmin")),str(target,"ref"),"T163 停用先提交",key())
                    :governance.revokeRole(principal(actor(s,"platformAdmin")),str(target,"ref"),"ORGANIZER_STAFF","T163 撤权先提交",key()),issue,"user_account");
            assertEquals(401,rejected.statusCode(),rejected.body()); evidence(action+(refresh?"-before-refresh":"-before-login"),rejected);
            assertEquals(401,send("/me/context",null,old.access(),null).statusCode());

            Scene before=scene(false); Session prior=login(before); Object user=actor(before,"reviewerA");
            MockHttpServletRequest request=new MockHttpServletRequest(); MockHttpServletResponse response=new MockHttpServletResponse();
            String[] issued=new String[1];
            Callable<?> first=()->{
                if(refresh) {
                    request.setCookies(new jakarta.servlet.http.Cookie("refresh_token",prior.refresh()),new jakarta.servlet.http.Cookie("csrf_token",prior.csrf()));
                    request.addHeader("X-CSRF-Token",prior.csrf());
                    issued[0]=authentication.refresh(request,response).accessToken();
                } else {
                    LoginRequest body=new LoginRequest(db.queryForObject("SELECT login_identifier FROM user_account WHERE account_id=?",String.class,num(user,"id")),PASSWORD);
                    issued[0]=authentication.login(body,request,response).accessToken();
                }
                return true;
            };
            HttpResponse<String> revoked=heldRace(first,()->raw(before,"/test/account-access",actor(before,"platformAdmin"),accessBody(before,action),key()),"user_account");
            assertEquals(200,revoked.statusCode(),revoked.body());
            assertEquals(401,send("/me/context",null,issued[0],null).statusCode());
            HttpResponse<String> oldRefresh=send("/auth/refresh",prior,null,Map.of());
            assertEquals(401,oldRefresh.statusCode(),oldRefresh.body());
            evidence(action+(refresh?"-refresh-first-old-refresh-rejected":"-login-first-old-refresh-rejected"),oldRefresh);
        }
        }
    }

    @Test void cascadeMemberRevocationSerializesGrantAndAssignmentInBothOrders() throws Exception {
        for(boolean assignment:List.of(false,true)) {
            Scene s=scene(false); String member=member(s);
            String path="/markets/"+market(s)+(assignment?"/reviewer-assignments":"/authorizations");
            Map<String,Object> body=assignment?Map.of("memberRef",member,"assignedAt",now().toString(),"changeReason","T163 并发指派")
                    :Map.of("memberRef",member,"authorizationScopeCode","APPLICATION_REVIEW_ASSIST","effectiveAt",now().toString());
            HttpResponse<String> rejected=heldRace(()->members.revoke(principal(actor(s,"adminA")),str(s.f(),"orgA"),member,new RevokeRequest(0L,"T163 先撤成员"),key()),
                    ()->raw(s,path,actor(s,"adminA"),body,key()),"business_role");
            assertEquals(404,rejected.statusCode(),rejected.body()); evidence(assignment?"revoke-before-assignment":"revoke-before-authorization",rejected);

            Scene granted=scene(false); String target=member(granted); long market=num(granted.f(),"marketAId");
            db.update("UPDATE activity_reviewer_assignment SET is_current=0,ended_at=UTC_TIMESTAMP(6) WHERE market_id=?",market);
            if(!assignment) { db.update("UPDATE market_authorization SET is_current=0,revoked_at=UTC_TIMESTAMP(6) WHERE market_id=? AND authorization_scope_code='APPLICATION_REVIEW_ASSIST'",market); }
            Callable<?> first=assignment?()->reviewers.assign(principal(actor(granted,"adminA")),market(granted),
                    json.convertValue(Map.of("memberRef",target,"assignedAt",now().toString(),"changeReason","T163 指派先提交"),AssignReviewerRequest.class),key())
                    :()->authorizations.grant(principal(actor(granted,"adminA")),market(granted),
                    json.convertValue(Map.of("memberRef",target,"authorizationScopeCode","APPLICATION_REVIEW_ASSIST","effectiveAt",now().toString()),GrantAuthorizationRequest.class),key());
            HttpResponse<String> revoked=heldRace(first,()->raw(granted,memberPath(granted,target),actor(granted,"adminA"),revokeBody(0),key()),"business_role");
            assertEquals(200,revoked.statusCode(),revoked.body());
            assertEquals(0,count("SELECT COUNT(*) FROM market_authorization WHERE market_id=? AND is_current=1",market));
            assertEquals(0,count("SELECT COUNT(*) FROM activity_reviewer_assignment WHERE market_id=? AND is_current=1",market));
        }
    }

    @Test void cascadeMemberRevocationCatchesIssuedSessionsAndNewLoginHasNoOrganization() throws Exception {
        for(boolean refresh:List.of(false,true)) {
            Scene s=scene(false); Session old=login(s); Object target=actor(s,"reviewerA");
            String login=db.queryForObject("SELECT login_identifier FROM user_account WHERE account_id=?",String.class,num(target,"id"));
            HttpResponse<String> response=heldRace(()->members.revoke(principal(actor(s,"adminA")),str(s.f(),"orgA"),
                            member(s),new RevokeRequest(0L,"T163 成员撤权先提交"),key()),
                    ()->send(refresh?"/auth/refresh":"/auth/login",refresh?old:null,null,
                            refresh?Map.of():Map.of("loginIdentifier",login,"password",PASSWORD)),"user_account");
            assertEquals(refresh?401:200,response.statusCode());
            assertEquals(401,send("/me/context",null,old.access(),null).statusCode());
            if(!refresh) {
                JsonNode context=json.readTree(response.body()).path("data").path("context");
                assertFalse(context.path("scopeConfirmed").asBoolean()); assertTrue(context.path("organizer").isNull());
                assertNotEquals(200,send("/markets/"+market(s),null,session(response).access(),null).statusCode());
            }
            System.out.println("T163_EVIDENCE member-revoke-before-"+(refresh?"refresh":"login")+" status="+response.statusCode()+" oldAccessRejected=true organizationScopeAbsent=true");

            Scene issuedFirst=scene(false); Session prior=login(issuedFirst); Object user=actor(issuedFirst,"reviewerA");
            String member=member(issuedFirst); String[] issued=new String[1];
            Callable<?> issue=()->{
                MockHttpServletRequest request=new MockHttpServletRequest(); MockHttpServletResponse outgoing=new MockHttpServletResponse();
                if(refresh) {
                    request.setCookies(new jakarta.servlet.http.Cookie("refresh_token",prior.refresh()),new jakarta.servlet.http.Cookie("csrf_token",prior.csrf()));
                    request.addHeader("X-CSRF-Token",prior.csrf());
                    issued[0]=authentication.refresh(request,outgoing).accessToken();
                } else {
                    issued[0]=authentication.login(new LoginRequest(db.queryForObject("SELECT login_identifier FROM user_account WHERE account_id=?",String.class,num(user,"id")),PASSWORD),request,outgoing).accessToken();
                }
                return true;
            };
            HttpResponse<String> revoked=heldRace(issue,()->raw(issuedFirst,memberPath(issuedFirst,member),
                    actor(issuedFirst,"adminA"),revokeBody(0),key()),"user_account");
            assertEquals(200,revoked.statusCode(),revoked.body());
            assertEquals(401,send("/me/context",null,issued[0],null).statusCode());
            assertEquals(401,send("/auth/refresh",prior,null,Map.of()).statusCode());
            assertEquals(0,count("SELECT COUNT(*) FROM auth_refresh_token WHERE account_id=? AND revoked_at IS NULL",num(user,"id")));
        }
    }

    @Test void cascadePublicPublishingAndOrganizationInvalidationSerializeWithoutRewritingLifecycle() throws Exception {
        for(boolean invalidateFirst:List.of(true,false)) {
            Scene s=scene(true); long version=db.queryForObject("SELECT version FROM food_market WHERE market_ref=?",Long.class,market(s));
            var invalid=json.convertValue(Map.of("expectedVersion",0,"reasonCode","INVALIDATED","reason","T163 发布竞态组织失效"),OrganizerCertificationInvalidationRequest.class);
            var publish=json.convertValue(Map.of("expectedVersion",version,"action","PUBLISH","reason","T163 发布竞态"),MarketPublicationRequest.class);
            Callable<?> first=invalidateFirst?()->organizations.invalidate(principal(actor(s,"platformAdmin")),str(s.f(),"orgA"),invalid,key())
                    :()->markets.publication(principal(actor(s,"adminA")),market(s),publish,key());
            Callable<HttpResponse<String>> second=invalidateFirst?()->raw(s,"/markets/"+market(s)+"/publication",actor(s,"adminA"),publish,key())
                    :()->raw(s,"/organizers/"+str(s.f(),"orgA")+"/certification/invalidation",actor(s,"platformAdmin"),invalid,key());
            HttpResponse<String> response=heldRace(first,second,"organizer");
            assertEquals(invalidateFirst?422:200,response.statusCode(),response.body());
            call(s,"GET","/public/markets/"+market(s),null,null,404);
            assertEquals("STARTED",db.queryForObject("SELECT lifecycle_status FROM food_market WHERE market_ref=?",String.class,market(s)));
        }
    }

    @Test void cascadePublicDecisionAndMerchantInvalidationUseOneLockOrder() throws Exception {
        for(boolean invalidateFirst:List.of(true,false)) {
            Scene s=scene(true); publish(s);
            JsonNode proposal=invoke(s.host(),"propose",s.f(),s.site(),0L,false);
            String pub=proposal.path("publicationRef").asText(),ref=prepareReview(s,false);
            var request=json.convertValue(reviewBody(ref),CertificationReviewRequestDTO.class);
            var decision=new CloseoutRequests.PublicationDecision(1L,"PUBLISH","T163 发布竞态");
            Callable<?> first=invalidateFirst?()->certifications.reviewCertification(principal(actor(s,"platformReviewer")),ref,request,key())
                    :()->closeout.decide(principal(actor(s,"adminA")),pub,decision,key());
            Callable<HttpResponse<String>> second=invalidateFirst?()->raw(s,"/participation-publications/"+pub+"/decisions",actor(s,"adminA"),decision,key())
                    :()->raw(s,"/certification-submissions/"+ref+"/reviews",actor(s,"platformReviewer"),request,key());
            HttpResponse<String> response=heldRace(first,second,"merchant");
            assertEquals(invalidateFirst?422:200,response.statusCode(),response.body()); evidence("merchant-publication-race-invalidFirst="+invalidateFirst,response);
            assertEquals(0,publicRows(s).path("total").asInt());
            assertEquals(invalidateFirst?"PENDING":"PUBLISHED",db.queryForObject("SELECT state_code FROM participation_publication WHERE publication_ref=?",String.class,pub));
        }
    }

    @Test void cascadeRequiredAuditFailureRollsBackAndNotificationFailureDoesNot() {
        Scene s=scene(false); String ref=member(s); seedDuty(s,"ADMISSION_REVIEW",num(s.f(),"marketAId"));
        long account=num(actor(s,"reviewerA"),"id");
        var authorizationsBefore=db.queryForList("SELECT authorization_ref,is_current,version FROM market_authorization WHERE organizer_id=? ORDER BY authorization_ref",org(s));
        var assignmentsBefore=db.queryForList("SELECT assignment_ref,is_current,version FROM activity_reviewer_assignment WHERE organizer_id=? ORDER BY assignment_ref",org(s));
        long auditBefore=count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?",org(s));
        long todoBefore=count("SELECT COUNT(*) FROM todo_item WHERE organizer_id=?",org(s));
        long transferredBefore=count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_state_code='TRANSFERRED'",account);
        String trigger="t163_audit_"+key();
        db.execute("CREATE TRIGGER "+trigger+" BEFORE INSERT ON audit_log FOR EACH ROW BEGIN IF NEW.action_code='ORGANIZER_MEMBER_REVOKED' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T163 required audit failure'; END IF; END");
        try {
            HttpResponse<String> response=raw(s,memberPath(s,ref),actor(s,"adminA"),revokeBody(0),key());
            assertTrue(response.statusCode()>=500,response.body());
            assertEquals(1,count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1",ref));
            assertEquals(1,count("SELECT COUNT(*) FROM auth_refresh_token WHERE account_id=? AND revoked_at IS NULL",account));
            assertEquals(transferredBefore,count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_state_code='TRANSFERRED'",account));
            assertEquals(authorizationsBefore,db.queryForList("SELECT authorization_ref,is_current,version FROM market_authorization WHERE organizer_id=? ORDER BY authorization_ref",org(s)));
            assertEquals(assignmentsBefore,db.queryForList("SELECT assignment_ref,is_current,version FROM activity_reviewer_assignment WHERE organizer_id=? ORDER BY assignment_ref",org(s)));
            assertEquals(auditBefore,count("SELECT COUNT(*) FROM audit_log WHERE organizer_id=?",org(s)));
            assertEquals(todoBefore,count("SELECT COUNT(*) FROM todo_item WHERE organizer_id=?",org(s)));
        } finally { db.execute("DROP TRIGGER "+trigger); }
        String notice="t163_notice_"+key();
        db.execute("CREATE TRIGGER "+notice+" BEFORE INSERT ON notification FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='T163 notification failure'");
        try {
            HttpResponse<String> response=raw(s,memberPath(s,ref),actor(s,"adminA"),revokeBody(0),key());
            assertEquals(200,response.statusCode(),response.body()); evidence("notice-failure-keeps-revocation",response);
            assertEquals(0,count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1",ref));
        } finally { db.execute("DROP TRIGGER "+notice); }
    }

    @Test void cascadeFutureDatedDependenciesAreRevokedWithoutViolatingTimeChecks() {
        Scene s=scene(false); String ref=member(s);
        db.update("UPDATE organizer_member SET effective_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE member_ref=?",ref);
        db.update("UPDATE market_authorization SET effective_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?)",ref);
        db.update("UPDATE activity_reviewer_assignment SET assigned_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?)",ref);
        HttpResponse<String> response=raw(s,memberPath(s,ref),actor(s,"adminA"),revokeBody(0),key());
        assertEquals(200,response.statusCode(),response.body()); evidence("future-dated-member-revoked",response);
        assertEquals(0,count("SELECT COUNT(*) FROM market_authorization WHERE organizer_member_id=(SELECT organizer_member_id FROM organizer_member WHERE member_ref=?) AND is_current=1",ref));
    }

    @Test void cascadeMissingResponsibleAdminRejectsTheWholeChange() {
        Scene s=scene(false); String ref=member(s);
        seedDuty(s,"ADMISSION_REVIEW",num(s.f(),"marketAId"));
        db.update("UPDATE organizer_member SET is_current=0,revoked_at=UTC_TIMESTAMP(6) WHERE organizer_id=? AND account_id=?",org(s),num(actor(s,"adminA"),"id"));
        HttpResponse<String> response=raw(s,"/test/account-access",actor(s,"platformAdmin"),accessBody(s,"REVOKE"),key());
        assertEquals(503,response.statusCode(),response.body()); evidence("missing-owner-keeps-transaction-atomic",response);
        assertEquals(1,count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1",ref));
        assertEquals(1,count("SELECT COUNT(*) FROM account_role ar JOIN business_role br ON br.role_id=ar.role_id WHERE ar.account_id=? AND br.role_code='ORGANIZER_STAFF' AND ar.revoked_at IS NULL",num(actor(s,"reviewerA"),"id")));
    }

    @Test void cascadeOnsiteFactFinishesBeforeRevocationWithoutParentForeignKeyInversion() throws Exception {
        Scene s=scene(false); String member=member(s);
        long version=db.queryForObject("SELECT version FROM onsite_participation WHERE onsite_ref=?",Long.class,s.site());
        HttpResponse<String> response=heldRace(()->onsite.attend(principal(actor(s,"reviewerA")),s.site(),
                        new OnsiteRequests.Attendance(version,"NORMAL",now(),"T163 先形成客观到场事实"),key()),
                ()->raw(s,memberPath(s,member),actor(s,"adminA"),revokeBody(0),key()),"food_market");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("CHECKED_IN",db.queryForObject("SELECT attendance_status FROM onsite_participation WHERE onsite_ref=?",String.class,s.site()));
        call(s,"GET","/me/context",actor(s,"reviewerA"),null,401);
    }

    @Test void cascadeInFlightTodoAcknowledgementAndDisableDoNotReverseForeignKeyLocks() throws Exception {
        Scene s=scene(false); Object reviewer=actor(s,"platformReviewer");
        String ref=todos.createRequired(new TodoService.TodoCommand(num(reviewer,"id"),null,null,
                "T163_DISABLE_ACK:"+key(),"SUBJECT_CERTIFICATION_REVIEW","停用并发责任","虚构待办",null));
        // 在真实待办入口的首个行锁之后暂停，以强制覆盖停用和审计外键之间的交错。
        HttpResponse<String> response=heldRace(()->db.queryForList("SELECT todo_item_id FROM todo_item WHERE todo_ref=? FOR UPDATE",ref),
                ()->raw(s,"/test/account-access",actor(s,"platformAdmin"),
                        Map.of("accountRef",str(reviewer,"ref"),"action","DISABLE"),key()),"todo_item",
                ()->todos.acknowledge(principal(reviewer),ref,0L));
        assertEquals(200,response.statusCode(),response.body()); evidence("disable-after-in-flight-acknowledgement",response);
        assertEquals("TRANSFERRED",db.queryForObject("SELECT todo_state_code FROM todo_item WHERE todo_ref=?",String.class,ref));
        assertNotNull(db.queryForObject("SELECT acknowledged_at FROM todo_item WHERE todo_ref=?",LocalDateTime.class,ref));
        call(s,"GET","/me/context",reviewer,null,401);
    }

    @Test void cascadeDisableLockUpgradeConflictRollsBackTheWholeCascade() {
        Scene s=scene(false); String member=member(s); long account=num(actor(s,"reviewerA"),"id");
        seedDuty(s,"ADMISSION_REVIEW",num(s.f(),"marketAId"));
        var before=db.queryForList("SELECT todo_ref,todo_state_code,version FROM todo_item WHERE assignee_account_id=? ORDER BY todo_ref",account);
        HttpResponse<String> response=new TransactionTemplate(transactionManager).execute(status->{
            accounts.selectByAccountRefForShare(str(actor(s,"reviewerA"),"ref"));
            return raw(s,"/test/account-access",actor(s,"platformAdmin"),accessBody(s,"DISABLE"),key());
        });
        assertEquals(409,response.statusCode(),response.body()); evidence("disable-nowait-conflict-atomic",response);
        assertEquals("ACTIVE",db.queryForObject("SELECT account_status_code FROM user_account WHERE account_id=?",String.class,account));
        assertEquals(1,count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1",member));
        assertEquals(1,count("SELECT COUNT(*) FROM auth_refresh_token WHERE account_id=? AND revoked_at IS NULL",account));
        assertEquals(before,db.queryForList("SELECT todo_ref,todo_state_code,version FROM todo_item WHERE assignee_account_id=? ORDER BY todo_ref",account));
        assertEquals(200,raw(s,"/test/account-access",actor(s,"platformAdmin"),accessBody(s,"DISABLE"),key()).statusCode());
    }
}
