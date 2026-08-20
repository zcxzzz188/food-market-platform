package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.domain.dto.market.AssignReviewerRequest;
import com.zcx.domain.dto.organization.GrantMemberRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.market.MarketAuthorizationService;
import com.zcx.service.organization.OrganizerMemberService;
import com.zcx.service.market.ReviewerAssignmentService;
import com.zcx.service.ServiceResult;
import com.zcx.service.ScopeGuard;
import com.zcx.service.notice.TodoService;
import jakarta.servlet.http.Cookie;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Slice 0 真实 MySQL API、安全、租户、并发、幂等、审计和 Notice/Todo 门禁。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Slice0FullStackMySqlIT {

    private static final String PASSWORD = "slice0-gate-password";
    private static final String ORG_A = "org_11111111111111111111111111111111";
    private static final String ORG_B = "org_22222222222222222222222222222222";
    private static final String MARKET_A = "mkt_33333333333333333333333333333333";
    private static final String MARKET_B = "mkt_44444444444444444444444444444444";
    private static final String MEMBER_ADMIN_A = "mem_11111111111111111111111111111111";
    private static final String MEMBER_STAFF_A = "mem_22222222222222222222222222222222";
    private static final String MEMBER_MERCHANT_A = "mem_33333333333333333333333333333333";
    private static final String MEMBER_ADMIN_B = "mem_44444444444444444444444444444444";
    private static final String AUTH_STAFF_A = "authz_11111111111111111111111111111111";

    private static final Map<String, String> ACCOUNT_REFS = Map.ofEntries(
            Map.entry("adminA", "acct_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
            Map.entry("staffA", "acct_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"),
            Map.entry("merchantA", "acct_cccccccccccccccccccccccccccccccc"),
            Map.entry("adminB", "acct_dddddddddddddddddddddddddddddddd"),
            Map.entry("platform", "acct_eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"),
            Map.entry("certReviewer", "acct_ffffffffffffffffffffffffffffffff"),
            Map.entry("staffB", "acct_11111111111111111111111111111111"),
            Map.entry("staffC", "acct_22222222222222222222222222222222"),
            Map.entry("staffD", "acct_33333333333333333333333333333333"));

    private static final KeyPair KEY_PAIR = createKeyPair();
    private static final String CSRF_SECRET =
            "slice0-gate-csrf-secret-20260814-abcdefghijklmnopqrstuvwxyz";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private JdbcTemplate privilegedJdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ScopeGuard scopeGuard;

    @Autowired
    private OrganizerMemberService organizerMemberService;

    @Autowired
    private MarketAuthorizationService marketAuthorizationService;

    @Autowired
    private ReviewerAssignmentService reviewerAssignmentService;

    @Autowired
    private TodoService todoService;

    private final Map<String, Long> accountIds = new HashMap<>();
    private final Map<String, AuthSession> sessions = new HashMap<>();
    private String grantedStaffBMemberRef;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.enabled", () -> true);
        registry.add("security.jwt.issuer", () -> "slice0-gate-issuer");
        registry.add("security.jwt.audience", () -> "slice0-gate-audience");
        registry.add("security.jwt.key-id", () -> "slice0-gate-kid");
        registry.add("security.jwt.private-key", () -> pem("PRIVATE KEY", KEY_PAIR.getPrivate().getEncoded()));
        registry.add("security.jwt.public-key", () -> pem("PUBLIC KEY", KEY_PAIR.getPublic().getEncoded()));
        registry.add("security.jwt.csrf-secret", () -> CSRF_SECRET);
        registry.add("security.cookie.local-profile", () -> true);
    }

    @BeforeAll
    void seed() {
        String rootPassword = System.getenv("SLICE0_GATE_ROOT_PASSWORD");
        assertNotNull(rootPassword);
        DriverManagerDataSource privilegedDataSource = new DriverManagerDataSource(
                System.getenv("APP_DB_URL"), "root", rootPassword);
        privilegedJdbcTemplate = new JdbcTemplate(privilegedDataSource);
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS=0");
        for (String table : List.of("notification", "todo_item", "audit_log",
                "activity_reviewer_assignment", "market_authorization", "organizer_member",
                "food_market", "organizer", "auth_refresh_token", "account_role", "user_account")) {
            jdbcTemplate.execute("TRUNCATE TABLE " + table);
        }
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS=1");

        for (Map.Entry<String, String> entry : ACCOUNT_REFS.entrySet()) {
            seedAccount(entry.getKey(), entry.getValue(), loginName(entry.getKey()));
        }
        seedRole("adminA", "ORGANIZER_ADMIN");
        seedRole("staffA", "ORGANIZER_STAFF");
        seedRole("merchantA", "FOOD_MERCHANT");
        seedRole("adminB", "ORGANIZER_ADMIN");
        seedRole("platform", "PLATFORM_ADMIN");
        seedRole("certReviewer", "PLATFORM_CERT_REVIEWER");
        seedRole("staffB", "ORGANIZER_STAFF");
        seedRole("staffC", "ORGANIZER_STAFF");
        seedRole("staffD", "ORGANIZER_STAFF");

        LocalDateTime now = LocalDateTime.now().minusDays(1);
        seedOrganizer(ORG_A, "验证组织 A", accountIds.get("adminA"));
        seedOrganizer(ORG_B, "验证组织 B", accountIds.get("adminB"));
        seedMarket(MARKET_A, ORG_A, "验证市集 A", accountIds.get("adminA"));
        seedMarket(MARKET_B, ORG_B, "验证市集 B", accountIds.get("adminB"));
        seedMember(MEMBER_ADMIN_A, ORG_A, "adminA", now);
        seedMember(MEMBER_STAFF_A, ORG_A, "staffA", now);
        seedMember(MEMBER_MERCHANT_A, ORG_A, "merchantA", now);
        seedMember(MEMBER_ADMIN_B, ORG_B, "adminB", now);
        seedAuthorization(AUTH_STAFF_A, ORG_A, MARKET_A, MEMBER_STAFF_A, now);
        assertEquals("ORGANIZER_ADMIN", scopeGuard.resolveRole(accountIds.get("adminA")).roleCode());
    }

    @AfterAll
    void dropGateTriggers() {
        privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_audit_failure");
        privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_todo_failure");
        privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_notification_failure");
    }

    @Test
    @Order(1)
    void authenticatesAllFiveRolesAndEnforcesABScope() throws Exception {
        for (String account : List.of("adminA", "staffA", "merchantA", "adminB", "platform", "certReviewer")) {
            sessions.put(account, login(account));
            assertFalse(sessions.get(account).accessToken().isBlank());
        }

        assertContext("adminA", "ORGANIZER_ADMIN", ORG_A);
        assertContext("staffA", "ORGANIZER_STAFF", ORG_A);
        assertContext("merchantA", "FOOD_MERCHANT", null);
        assertContext("adminB", "ORGANIZER_ADMIN", ORG_B);
        assertContext("platform", "PLATFORM_ADMIN", null);
        assertContext("certReviewer", "PLATFORM_CERT_REVIEWER", null);

        mockMvc.perform(get("/api/v1/me/context"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .header("Authorization", bearer("adminA")))
                .andExpect(status().isOk());
        MvcResult crossTenant = mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .header("Authorization", bearer("adminB")))
                .andExpect(status().isNotFound()).andReturn();
        assertFalse(crossTenant.getResponse().getContentAsString().contains(ORG_A));
        mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members", ORG_B)
                        .header("Authorization", bearer("adminA")))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("loginIdentifier", loginName("adminA"), "password", "wrong"))))
                .andExpect(status().isUnauthorized());
        assertTrue(count("SELECT COUNT(*) FROM audit_log WHERE action_code='AUTH_LOGIN_FAILURE'") > 0);
    }

    @Test
    @Order(2)
    void coversIdempotencyTenantPaginationAuthorizationHistoryNoticeAndTodo() throws Exception {
        LocalDateTime start = LocalDateTime.now().minusMinutes(1).withNano(0);
        Map<String, Object> grantBody = new LinkedHashMap<>();
        grantBody.put("accountRef", ACCOUNT_REFS.get("staffB"));
        grantBody.put("effectiveAt", start.toString());
        grantBody.put("expiresAt", null);
        MvcResult firstGrant = mockMvc.perform(post("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .header("Authorization", bearer("adminA"))
                        .header("Idempotency-Key", "gate-member-idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json(grantBody)))
                .andExpect(status().isCreated()).andReturn();
        grantedStaffBMemberRef = data(firstGrant).path("memberRef").asText();
        assertEquals("false", firstGrant.getResponse().getHeader("Idempotency-Replayed"));

        MvcResult replay = mockMvc.perform(post("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .header("Authorization", bearer("adminA"))
                        .header("Idempotency-Key", "gate-member-idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json(grantBody)))
                .andExpect(status().isCreated()).andReturn();
        assertEquals("true", replay.getResponse().getHeader("Idempotency-Replayed"));
        assertEquals(grantedStaffBMemberRef, data(replay).path("memberRef").asText());
        assertEquals(1, count("SELECT COUNT(*) FROM audit_log WHERE idempotency_key_hash=SHA2('gate-member-idem-1',256)"));

        grantBody.put("effectiveAt", start.plusMinutes(1).toString());
        mockMvc.perform(post("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .header("Authorization", bearer("adminA"))
                        .header("Idempotency-Key", "gate-member-idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json(grantBody)))
                .andExpect(status().isConflict());

        JsonNode page = body(mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members", ORG_A)
                        .param("pageSize", "1")
                        .header("Authorization", bearer("adminA")))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1, page.path("data").path("records").size());
        assertEquals(4, page.path("data").path("total").asLong());
        assertEquals(1, page.path("data").path("pageNum").asInt());
        assertEquals(1, page.path("data").path("pageSize").asInt());
        assertEquals(4, count("SELECT COUNT(*) FROM organizer_member m JOIN organizer o ON o.organizer_id=m.organizer_id WHERE o.organizer_ref='" + ORG_A + "'"));
        assertEquals(1, count("SELECT COUNT(*) FROM organizer_member m JOIN organizer o ON o.organizer_id=m.organizer_id WHERE o.organizer_ref='" + ORG_B + "'"));

        Map<String, Object> authorizationBody = new LinkedHashMap<>();
        authorizationBody.put("memberRef", MEMBER_MERCHANT_A);
        authorizationBody.put("authorizationScopeCode", "ONSITE_OPERATION_ASSIST");
        authorizationBody.put("effectiveAt", start.toString());
        authorizationBody.put("expiresAt", null);
        MvcResult authorization = mockMvc.perform(post("/api/v1/markets/{marketRef}/authorizations", MARKET_A)
                        .header("Authorization", bearer("adminA"))
                        .header("Idempotency-Key", "gate-auth-idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json(authorizationBody)))
                .andReturn();
        assertEquals(201, authorization.getResponse().getStatus(), authorization.getResponse().getContentAsString());
        String authorizationRef = data(authorization).path("authorizationRef").asText();

        Map<String, Object> assignmentBody = new LinkedHashMap<>();
        assignmentBody.put("memberRef", MEMBER_STAFF_A);
        assignmentBody.put("assignedAt", start.toString());
        assignmentBody.put("changeReason", "真实 MySQL 门禁首次指定");
        assignmentBody.put("expectedVersion", null);
        MvcResult assignment = mockMvc.perform(post("/api/v1/markets/{marketRef}/reviewer-assignments", MARKET_A)
                        .header("Authorization", bearer("adminA"))
                        .header("Idempotency-Key", "gate-assignment-idem-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json(assignmentBody)))
                .andExpect(status().isCreated()).andReturn();
        String assignmentRef = data(assignment).path("assignmentRef").asText();

        sessions.put("staffB", login("staffB"));
        JsonNode staffTodos = body(mockMvc.perform(get("/api/v1/me/todos")
                        .header("Authorization", bearer("staffA")))
                .andExpect(status().isOk()).andReturn());
        String todoRef = null;
        long todoVersion = -1L;
        for (JsonNode item : staffTodos.path("data").path("records")) {
            if ("ACTIVITY_REVIEWER_ASSIGNED".equals(item.path("typeCode").asText())) {
                todoRef = item.path("todoRef").asText();
                todoVersion = item.path("version").asLong();
                break;
            }
        }
        assertNotNull(todoRef);
        mockMvc.perform(post("/api/v1/todos/{todoRef}/acknowledge", todoRef)
                        .header("Authorization", bearer("staffA"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("expectedVersion", todoVersion))))
                .andExpect(status().isOk());
        JsonNode notifications = body(mockMvc.perform(get("/api/v1/me/notifications")
                        .header("Authorization", bearer("staffA")))
                .andExpect(status().isOk()).andReturn());
        assertTrue(notifications.path("data").path("records").size() > 0);

        body(mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members/{memberRef}/history", ORG_A,
                        grantedStaffBMemberRef).header("Authorization", bearer("adminA")))
                .andExpect(status().isOk()).andReturn());
        body(mockMvc.perform(get("/api/v1/markets/{marketRef}/authorizations/{authorizationRef}/history",
                        MARKET_A, authorizationRef).header("Authorization", bearer("adminA")))
                .andExpect(status().isOk()).andReturn());
        body(mockMvc.perform(get("/api/v1/markets/{marketRef}/reviewer-assignments/{assignmentRef}/history",
                        MARKET_A, assignmentRef).header("Authorization", bearer("adminA")))
                .andExpect(status().isOk()).andReturn());
        mockMvc.perform(get("/api/v1/organizers/{organizerRef}/members/{memberRef}/history", ORG_B,
                        MEMBER_ADMIN_B).header("Authorization", bearer("adminA")))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(3)
    void verifiesRefreshRotationReuseLogoutCsrfAndMysqlRevocation() throws Exception {
        AuthSession original = sessions.get("adminA");
        String family = family(original.accessToken());
        MvcResult rotatedResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", original.refreshToken()))
                        .cookie(new Cookie("csrf_token", original.csrfToken()))
                        .header("X-CSRF-Token", original.csrfToken()))
                .andExpect(status().isOk()).andReturn();
        AuthSession rotated = parseAuth(rotatedResult);
        assertNotNull(rotated.refreshToken());
        assertEquals(2, count("SELECT COUNT(*) FROM auth_refresh_token WHERE token_family_ref=?", family),
                "refresh rotation must retain both family facts");
        assertEquals(1, count("SELECT COUNT(*) FROM auth_refresh_token WHERE token_family_ref=? AND revoked_at IS NOT NULL", family));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", original.refreshToken()))
                        .cookie(new Cookie("csrf_token", original.csrfToken()))
                        .header("X-CSRF-Token", original.csrfToken()))
                .andExpect(status().isUnauthorized());
        assertEquals(2, count("SELECT COUNT(*) FROM auth_refresh_token WHERE token_family_ref=? AND revoked_at IS NOT NULL", family));
        mockMvc.perform(get("/api/v1/me/context").header("Authorization", "Bearer " + rotated.accessToken()))
                .andExpect(status().isUnauthorized());

        AuthSession logoutSession = login("adminA");
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", logoutSession.refreshToken()))
                        .cookie(new Cookie("csrf_token", logoutSession.csrfToken())))
                .andExpect(status().isForbidden());
        MvcResult logout = mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refresh_token", logoutSession.refreshToken()))
                        .cookie(new Cookie("csrf_token", logoutSession.csrfToken()))
                        .header("X-CSRF-Token", logoutSession.csrfToken())
                        .header("Idempotency-Key", "gate-logout-idem-1"))
                .andExpect(status().isNoContent()).andReturn();
        assertEquals("false", logout.getResponse().getHeader("Idempotency-Replayed"));
        MvcResult logoutReplay = mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refresh_token", logoutSession.refreshToken()))
                        .cookie(new Cookie("csrf_token", logoutSession.csrfToken()))
                        .header("X-CSRF-Token", logoutSession.csrfToken())
                        .header("Idempotency-Key", "gate-logout-idem-1"))
                .andExpect(status().isNoContent()).andReturn();
        assertEquals("true", logoutReplay.getResponse().getHeader("Idempotency-Replayed"));
        assertEquals(1, count("SELECT COUNT(*) FROM audit_log WHERE action_code='AUTH_LOGOUT' AND idempotency_key_hash=SHA2('gate-logout-idem-1',256)"));
    }

    @Test
    @Order(4)
    void verifiesConstraintsConcurrencyAndTransactionalFailureBoundaries() throws Exception {
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO organizer_member (member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,1,0,?,?,?)",
                "mem_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 999999L, accountIds.get("adminA"),
                LocalDateTime.now(), accountIds.get("adminA"), LocalDateTime.now(), LocalDateTime.now()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "INSERT INTO organizer_member (member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,1,0,?,?,?)",
                "mem_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", organizerId(ORG_A), accountIds.get("adminA"),
                LocalDateTime.now(), accountIds.get("adminA"), LocalDateTime.now(), LocalDateTime.now()));

        SecurityPrincipal admin = principal("adminA");
        long version = jdbcTemplate.queryForObject(
                "SELECT version FROM organizer_member WHERE member_ref=?", Long.class, grantedStaffBMemberRef);
        ConcurrentOutcome revokeOutcome = runConcurrently(
                () -> organizerMemberService.revoke(admin, ORG_A, grantedStaffBMemberRef,
                        new RevokeRequest(version, "并发撤回一"), "gate-concurrent-revoke-1"),
                () -> organizerMemberService.revoke(admin, ORG_A, grantedStaffBMemberRef,
                        new RevokeRequest(version, "并发撤回二"), "gate-concurrent-revoke-2"));
        assertEquals(1, revokeOutcome.successes(), revokeOutcome.errors().toString());
        assertEquals(1, revokeOutcome.errors().size(), revokeOutcome.errors().toString());
        assertEquals(0, count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1", grantedStaffBMemberRef));
        assertEquals(0, count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND current_unique_marker IS NOT NULL", grantedStaffBMemberRef));

        LocalDateTime assignedAt = LocalDateTime.now().minusMinutes(1).withNano(0);
        ConcurrentOutcome assignmentOutcome = runConcurrently(
                () -> reviewerAssignmentService.assign(admin, MARKET_A,
                        new AssignReviewerRequest(MEMBER_STAFF_A, assignedAt, "并发责任一", 0L),
                        "gate-concurrent-assignment-1"),
                () -> reviewerAssignmentService.assign(admin, MARKET_A,
                        new AssignReviewerRequest(MEMBER_ADMIN_A, assignedAt, "并发责任二", 0L),
                        "gate-concurrent-assignment-2"));
        assertEquals(1, count("SELECT COUNT(*) FROM activity_reviewer_assignment WHERE market_id=? AND is_current=1",
                marketId(MARKET_A)));
        assertTrue(assignmentOutcome.successes() >= 1);

        Map<String, Object> pending = jdbcTemplate.queryForMap(
                "SELECT todo_ref,version,assignee_account_id FROM todo_item "
                        + "WHERE assignee_account_id IN (?,?) AND acknowledged_at IS NULL "
                        + "ORDER BY todo_item_id DESC LIMIT 1",
                accountIds.get("adminA"), accountIds.get("staffA"));
        long todoVersion = ((Number) pending.get("version")).longValue();
        String todoRef = (String) pending.get("todo_ref");
        String todoOwner = accountIds.get("adminA").equals(((Number) pending.get("assignee_account_id")).longValue())
                ? "adminA" : "staffA";
        ConcurrentOutcome todoOutcome = runConcurrently(
                () -> todoService.acknowledge(principal(todoOwner), todoRef, todoVersion),
                () -> todoService.acknowledge(principal(todoOwner), todoRef, todoVersion));
        assertEquals(1, todoOutcome.successes());
        assertEquals(1, todoOutcome.errors().size());

        privilegedJdbcTemplate.execute("CREATE TRIGGER gate_audit_failure BEFORE INSERT ON audit_log FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='gate audit failure'");
        try {
            assertThrows(RuntimeException.class, () -> organizerMemberService.grant(admin, ORG_A,
                    new GrantMemberRequest(ACCOUNT_REFS.get("staffC"), assignedAt, null),
                    "gate-required-audit-failure"));
        } finally {
            privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_audit_failure");
        }
        assertEquals(0, count("SELECT COUNT(*) FROM organizer_member m JOIN user_account a ON a.account_id=m.account_id WHERE a.account_ref=? AND m.is_current=1", ACCOUNT_REFS.get("staffC")));

        int assignmentCount = count("SELECT COUNT(*) FROM activity_reviewer_assignment");
        privilegedJdbcTemplate.execute("CREATE TRIGGER gate_todo_failure BEFORE INSERT ON todo_item FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='gate todo failure'");
        try {
            assertThrows(RuntimeException.class, () -> reviewerAssignmentService.assign(admin, MARKET_A,
                    new AssignReviewerRequest(MEMBER_ADMIN_A, assignedAt, "关键待办失败回滚", null),
                    "gate-required-todo-failure"));
        } finally {
            privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_todo_failure");
        }
        assertEquals(assignmentCount, count("SELECT COUNT(*) FROM activity_reviewer_assignment"));

        privilegedJdbcTemplate.execute("CREATE TRIGGER gate_notification_failure BEFORE INSERT ON notification FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='gate notification failure'");
        String noticeFailureMember;
        try {
            ServiceResult<?> result = organizerMemberService.grant(admin, ORG_A,
                    new GrantMemberRequest(ACCOUNT_REFS.get("staffD"), assignedAt, null),
                    "gate-notification-failure");
            noticeFailureMember = ((com.zcx.domain.vo.organization.OrganizationViews.OrganizerMember) result.data()).memberRef();
        } finally {
            privilegedJdbcTemplate.execute("DROP TRIGGER IF EXISTS gate_notification_failure");
        }
        assertEquals(1, count("SELECT COUNT(*) FROM organizer_member WHERE member_ref=? AND is_current=1", noticeFailureMember));
        assertEquals(0, count("SELECT COUNT(*) FROM notification WHERE notification_type_code='ORGANIZER_MEMBER_GRANTED' AND recipient_account_id=?", accountIds.get("staffD")));
        assertTrue(count("SELECT COUNT(*) FROM audit_log WHERE action_code='NOTICE_DELIVERY_FAILED' AND result_code='FAILURE'") > 0);
    }

    private void assertContext(String account, String role, String organizerRef) throws Exception {
        JsonNode context = data(mockMvc.perform(get("/api/v1/me/context")
                        .header("Authorization", bearer(account)))
                .andExpect(status().isOk()).andReturn());
        assertEquals(role, context.path("role").asText());
        if (organizerRef == null) {
            assertTrue(context.path("organizer").isNull());
        } else {
            assertEquals(organizerRef, context.path("organizer").path("ref").asText());
        }
    }

    private AuthSession login(String account) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("loginIdentifier", loginName(account), "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        return parseAuth(result);
    }

    private AuthSession parseAuth(MvcResult result) throws Exception {
        JsonNode data = data(result);
        Cookie refresh = result.getResponse().getCookie("refresh_token");
        Cookie csrf = result.getResponse().getCookie("csrf_token");
        assertNotNull(refresh);
        assertNotNull(csrf);
        return new AuthSession(data.path("accessToken").asText(), refresh.getValue(), csrf.getValue());
    }

    private String bearer(String account) {
        return "Bearer " + sessions.get(account).accessToken();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode data(MvcResult result) throws Exception {
        return body(result).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private SecurityPrincipal principal(String account) {
        return new SecurityPrincipal(accountIds.get(account), ACCOUNT_REFS.get(account),
                "fam_" + "9".repeat(32));
    }

    private ConcurrentOutcome runConcurrently(ThrowingAction first, ThrowingAction second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        Callable<Void> wrapFirst = concurrentTask(first, ready, start, successes, errors);
        Callable<Void> wrapSecond = concurrentTask(second, ready, start, successes, errors);
        try {
            Future<Void> one = executor.submit(wrapFirst);
            Future<Void> two = executor.submit(wrapSecond);
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            collect(one, errors);
            collect(two, errors);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
        return new ConcurrentOutcome(successes.get(), errors);
    }

    private Callable<Void> concurrentTask(ThrowingAction action,
                                          CountDownLatch ready,
                                          CountDownLatch start,
                                          AtomicInteger successes,
                                          List<Throwable> errors) {
        return () -> {
            ready.countDown();
            start.await(10, TimeUnit.SECONDS);
            try {
                action.run();
                successes.incrementAndGet();
            } catch (Throwable throwable) {
                errors.add(throwable);
            }
            return null;
        };
    }

    private void collect(Future<Void> future, List<Throwable> errors) throws Exception {
        try {
            future.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException exception) {
            errors.add(exception.getCause());
        }
    }

    private void seedAccount(String key, String accountRef, String loginIdentifier) {
        LocalDateTime now = LocalDateTime.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,?,?,?)",
                accountRef, loginIdentifier, passwordEncoder.encode(PASSWORD), "ACTIVE", now, now);
        accountIds.put(key, jdbcTemplate.queryForObject(
                "SELECT account_id FROM user_account WHERE account_ref=?", Long.class, accountRef));
        String storedHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM user_account WHERE account_ref=?", String.class, accountRef);
        assertTrue(passwordEncoder.matches(PASSWORD, storedHash));
    }

    private void seedRole(String account, String roleCode) {
        Long roleId = jdbcTemplate.queryForObject("SELECT role_id FROM business_role WHERE role_code=?", Long.class, roleCode);
        jdbcTemplate.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) VALUES (?,?,?,?)",
                accountIds.get(account), roleId, LocalDateTime.now().minusDays(1), LocalDateTime.now().minusDays(1));
    }

    private void seedOrganizer(String organizerRef, String displayName, Long createdBy) {
        LocalDateTime now = LocalDateTime.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO organizer (organizer_ref,display_name,created_by_account_id,version,created_at,updated_at) VALUES (?,?,?,0,?,?)",
                organizerRef, displayName, createdBy, now, now);
    }

    private void seedMarket(String marketRef, String organizerRef, String displayName, Long createdBy) {
        LocalDateTime now = LocalDateTime.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO food_market (market_ref,organizer_id,display_name,created_by_account_id,version,created_at,updated_at) VALUES (?,?,?, ?,0,?,?)",
                marketRef, organizerId(organizerRef), displayName, createdBy, now, now);
    }

    private void seedMember(String memberRef, String organizerRef, String account, LocalDateTime effectiveAt) {
        LocalDateTime now = LocalDateTime.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO organizer_member (member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,1,0,?,?,?)",
                memberRef, organizerId(organizerRef), accountIds.get(account), effectiveAt,
                accountIds.get("adminA"), now, now);
    }

    private void seedAuthorization(String authorizationRef, String organizerRef, String marketRef,
                                   String memberRef, LocalDateTime effectiveAt) {
        LocalDateTime now = LocalDateTime.now().minusDays(1);
        jdbcTemplate.update("INSERT INTO market_authorization (authorization_ref,organizer_id,market_id,organizer_member_id,authorization_scope_code,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?,?,?,?,1,0,?,?,?)",
                authorizationRef, organizerId(organizerRef), marketId(marketRef), memberId(memberRef),
                "APPLICATION_REVIEW_ASSIST", effectiveAt, accountIds.get("adminA"), now, now);
    }

    private Long organizerId(String organizerRef) {
        return jdbcTemplate.queryForObject("SELECT organizer_id FROM organizer WHERE organizer_ref=?", Long.class, organizerRef);
    }

    private Long marketId(String marketRef) {
        return jdbcTemplate.queryForObject("SELECT market_id FROM food_market WHERE market_ref=?", Long.class, marketRef);
    }

    private Long memberId(String memberRef) {
        return jdbcTemplate.queryForObject("SELECT organizer_member_id FROM organizer_member WHERE member_ref=?", Long.class, memberRef);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private String loginName(String key) {
        return "slice0-gate-" + key;
    }

    private String family(String accessToken) throws Exception {
        String[] parts = accessToken.split("\\.", -1);
        return objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1])).path("sid").asText();
    }

    private static KeyPair createKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String pem(String label, byte[] bytes) {
        String encoded = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(bytes);
        return "-----BEGIN " + label + "-----\n" + encoded + "\n-----END " + label + "-----";
    }

    private record AuthSession(String accessToken, String refreshToken, String csrfToken) {
    }

    private record ConcurrentOutcome(int successes, List<Throwable> errors) {
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
