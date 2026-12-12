package com.zcx.service.objectstorage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.security.JwtService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.time.LocalDateTime;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockPart;
import org.springframework.mock.web.MockMultipartFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 独立真实 S3-Compatible 服务的私有对象生命周期验证；默认不连接外部对象存储。 */
@EnabledIfEnvironmentVariable(named = "SLICE2_REAL_S3_IT", matches = "true")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Transactional
class S3CompatibleObjectStoreIT extends com.zcx.support.IsolatedTestDatabaseGuard {

    private static final KeyPair KEY_PAIR = createKeyPair();

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.enabled", () -> true);
        registry.add("security.jwt.issuer", () -> "slice2-s3-issuer");
        registry.add("security.jwt.audience", () -> "slice2-s3-audience");
        registry.add("security.jwt.key-id", () -> "slice2-s3-kid");
        registry.add("security.jwt.private-key", () -> pem("PRIVATE KEY", KEY_PAIR.getPrivate().getEncoded()));
        registry.add("security.jwt.public-key", () -> pem("PUBLIC KEY", KEY_PAIR.getPublic().getEncoded()));
        registry.add("security.jwt.csrf-secret", () -> "slice2-s3-csrf-secret-20260821-abcdefghijklmnopqrstuvwxyz");
    }

    @Test
    void performsPrivateObjectLifecycleAgainstRealS3CompatibleService() throws Exception {
        byte[] content = "%PDF-1.7\nSlice 2 real object-store proof".getBytes(StandardCharsets.US_ASCII);
        String objectRef = "obj_" + UUID.randomUUID().toString().replace("-", "");
        S3CompatibleObjectStore store = new S3CompatibleObjectStore(
                required("APP_OBJECT_STORAGE_ENDPOINT"),
                required("APP_OBJECT_STORAGE_BUCKET"),
                required("APP_OBJECT_STORAGE_ACCESS_KEY"),
                required("APP_OBJECT_STORAGE_SECRET_KEY"),
                System.getenv().getOrDefault("APP_OBJECT_STORAGE_REGION", "us-east-1"));
        String expectedSha256 = sha256(content);
        try {
            PrivateObjectStore.StoredObject uploaded = store.put(objectRef, content, "application/pdf");
            assertEquals(objectRef, uploaded.objectRef());
            assertEquals("application/pdf", uploaded.mime());
            assertEquals(content.length, uploaded.sizeBytes());
            assertEquals(expectedSha256, uploaded.sha256());

            PrivateObjectStore.StoredObject headed = store.head(objectRef);
            assertEquals(content.length, headed.sizeBytes());
            assertEquals(expectedSha256, headed.sha256());

            PrivateObjectStore.StoredObject read = store.read(objectRef);
            try (var input = read.content()) {
                assertArrayEquals(content, input.readAllBytes());
            }
            assertEquals("application/pdf", read.mime());
            assertEquals(content.length, read.sizeBytes());

        } finally {
            store.delete(objectRef);
        }
        assertThrows(ObjectStoreException.class, () -> store.head(objectRef));
    }

    @Test
    void organizerMultipartUploadCreatesBoundFileMetadata() throws Exception {
        ApiFixture fixture = insertApiFixture();
        byte[] content = "%PDF-1.7\nSlice 2 API-SUP production proof".getBytes(StandardCharsets.US_ASCII);
        byte[] secondContent = "%PDF-1.7\nSlice 2 API-SUP second proof".getBytes(StandardCharsets.US_ASCII);
        S3CompatibleObjectStore store = new S3CompatibleObjectStore(
                required("APP_OBJECT_STORAGE_ENDPOINT"),
                required("APP_OBJECT_STORAGE_BUCKET"),
                required("APP_OBJECT_STORAGE_ACCESS_KEY"),
                required("APP_OBJECT_STORAGE_SECRET_KEY"),
                System.getenv().getOrDefault("APP_OBJECT_STORAGE_REGION", "us-east-1"));
        try {
            mockMvc.perform(multipart("/api/v1/organizers/{organizerRef}/certification", fixture.organizerRef())
                .part(new MockPart("materials[0].materialCode", null, "MAT-ORG-001".getBytes(StandardCharsets.UTF_8),
                        MediaType.TEXT_PLAIN))
                .part(new MockPart("materials[0].file", "license.pdf", content, MediaType.APPLICATION_PDF))
                .part(new MockPart("materials[1].materialCode", null, "MAT-ORG-002".getBytes(StandardCharsets.UTF_8),
                        MediaType.TEXT_PLAIN))
                .part(new MockPart("materials[1].file", "safety.pdf", secondContent, MediaType.APPLICATION_PDF))
                .part(new MockPart("expectedVersion", null, "0".getBytes(StandardCharsets.UTF_8), MediaType.TEXT_PLAIN))
                            .header("Authorization", "Bearer " + jwtService.issueAccess(
                                    fixture.accountRef(), fixture.familyRef(), Instant.now()).value())
                            .header("Idempotency-Key", "api-sup-owner-" + UUID.randomUUID()))
                    .andExpect(status().isCreated());

            var metadata = jdbcTemplate.queryForList(
                    "SELECT object_ref, owner_account_id, lifecycle_status_code FROM file_metadata WHERE owner_account_id=? ORDER BY file_metadata_id DESC",
                    fixture.accountId());
            assertEquals(2, metadata.size());
            metadata.forEach(row -> {
                assertEquals(fixture.accountId(), ((Number) row.get("owner_account_id")).longValue());
                assertEquals("BOUND", row.get("lifecycle_status_code"));
            });
            assertEquals(2, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM organizer_certification_material m "
                            + "JOIN organizer_certification_case c ON c.case_id=m.case_id "
                            + "JOIN organizer o ON o.organizer_id=c.organizer_id "
                            + "JOIN file_metadata f ON f.file_metadata_id=m.file_metadata_id "
                            + "WHERE o.organizer_ref=? AND f.owner_account_id=? AND f.lifecycle_status_code='BOUND'",
                    Integer.class, fixture.organizerRef(), fixture.accountId()));
        } finally {
            jdbcTemplate.queryForList(
                            "SELECT f.object_ref FROM organizer_certification_material m "
                                    + "JOIN organizer_certification_case c ON c.case_id=m.case_id "
                                    + "JOIN organizer o ON o.organizer_id=c.organizer_id "
                                    + "JOIN file_metadata f ON f.file_metadata_id=m.file_metadata_id "
                                    + "WHERE o.organizer_ref=?",
                            fixture.organizerRef())
                    .forEach(row -> store.delete((String) row.get("object_ref")));
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void merchantApiSupUploadCompletesAgainstRealS3AndBindsThroughCertificationSubmission() throws Exception {
        MerchantApiFixture fixture = insertMerchantApiFixture("merchant-api-sup");
        MerchantApiFixture other = insertMerchantApiFixture("other-merchant-api-sup");
        S3CompatibleObjectStore store = new S3CompatibleObjectStore(
                required("APP_OBJECT_STORAGE_ENDPOINT"),
                required("APP_OBJECT_STORAGE_BUCKET"),
                required("APP_OBJECT_STORAGE_ACCESS_KEY"),
                required("APP_OBJECT_STORAGE_SECRET_KEY"),
                System.getenv().getOrDefault("APP_OBJECT_STORAGE_REGION", "us-east-1"));
        List<String> objectRefs = new ArrayList<>();
        try {
            byte[] uncompletedContent = "%PDF-1.7\nuncompleted".getBytes(StandardCharsets.US_ASCII);
            List<String> uncompletedRefs = new ArrayList<>();
            for (int i = 0; i < 1; i++) {
                uncompletedRefs.add(createUploadIntent(fixture, uncompletedContent, "uncompleted-intent-" + i));
            }
            var unboundResponse = mockMvc.perform(post("/api/v1/merchants/{merchantRef}/subject-certifications/submissions",
                            fixture.merchantRef())
                    .header("Authorization", auth(fixture))
                    .header("Idempotency-Key", "uncompleted-bind")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(certificationBody(uncompletedRefs)))
                    .andExpect(status().isForbidden())
                    .andReturn().getResponse();
            assertEquals(403004, objectMapper.readTree(unboundResponse.getContentAsString()).path("code").asInt());
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM merchant_certification sc "
                            + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE sc.cert_kind_code='SUBJECT' AND me.merchant_ref=?",
                    Integer.class, fixture.merchantRef()));
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM merchant_certification_material m "
                            + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                            + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?",
                    Integer.class, fixture.merchantRef()));
            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM merchant_certification_material_file_link l "
                            + "JOIN merchant_certification_material m ON m.merchant_material_id=l.merchant_material_id "
                            + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                            + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?",
                    Integer.class, fixture.merchantRef()));

            mockMvc.perform(post("/api/v1/files/upload-intents")
                    .header("Authorization", auth(fixture))
                    .header("Idempotency-Key", "wrong-purpose")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"businessPurposeCode\":\"ACTIVITY_MATERIAL\",\"objectMime\":\"application/pdf\","
                            + "\"objectSizeBytes\":4,\"objectSha256\":\"" + "a".repeat(64) + "\"}"))
                    .andExpect(status().isUnprocessableEntity());

            String randomRef = "obj_" + UUID.randomUUID().toString().replace("-", "");
            byte[] crossMerchantContent = "%PDF-1.7\ncross-merchant".getBytes(StandardCharsets.US_ASCII);
            mockMvc.perform(multipart("/api/v1/files/{fileRef}/complete", randomRef)
                            .file(new MockMultipartFile("file", "evidence.pdf", "application/pdf", crossMerchantContent))
                            .header("Authorization", auth(fixture))
                            .header("Idempotency-Key", "random-complete"))
                    .andExpect(status().isForbidden());

            List<String> certificationRefs = new ArrayList<>();
            for (int i = 1; i <= 1; i++) {
                byte[] content = ("%PDF-1.7\nmerchant-certification-" + i + "-" + UUID.randomUUID())
                        .getBytes(StandardCharsets.US_ASCII);
                String fileRef = createUploadIntent(fixture, content, "merchant-cert-intent-" + i);
                completeUpload(fixture, fileRef, "merchant-cert-complete-" + i, content);
                certificationRefs.add(fileRef);
                objectRefs.add(fileRef);
            }

            String body = certificationBody(certificationRefs);
            mockMvc.perform(post("/api/v1/merchants/{merchantRef}/subject-certifications/submissions", fixture.merchantRef())
                    .header("Authorization", auth(fixture))
                    .header("Idempotency-Key", "merchant-certification-submit")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                    .andExpect(status().isAccepted());
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM merchant_certification_material_file_link l "
                            + "JOIN merchant_certification_material m ON m.merchant_material_id=l.merchant_material_id "
                            + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                            + "JOIN merchant me ON me.merchant_id=sc.merchant_id "
                            + "JOIN file_metadata f ON f.file_metadata_id=l.file_metadata_id "
                            + "WHERE me.merchant_ref=? AND sc.current_marker=1 AND f.owner_account_id=?",
                    Integer.class, fixture.merchantRef(), fixture.accountId()));

            mockMvc.perform(multipart("/api/v1/files/{fileRef}/complete", certificationRefs.get(0))
                            .file(new MockMultipartFile("file", "evidence.pdf", "application/pdf", crossMerchantContent))
                            .header("Authorization", auth(other))
                            .header("Idempotency-Key", "cross-merchant-complete"))
                    .andExpect(status().isForbidden());
            var crossBindResponse = mockMvc.perform(post("/api/v1/merchants/{merchantRef}/subject-certifications/submissions",
                            other.merchantRef())
                    .header("Authorization", auth(other))
                    .header("Idempotency-Key", "cross-merchant-bind")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(certificationBody(certificationRefs)))
                    .andExpect(status().isForbidden())
                    .andReturn().getResponse();
            assertEquals(403004, objectMapper.readTree(crossBindResponse.getContentAsString()).path("code").asInt());
        } finally {
            for (String objectRef : objectRefs) {
                store.delete(objectRef);
            }
            cleanupMerchantApiFixture(fixture);
            cleanupMerchantApiFixture(other);
        }
    }

    @Test
    void apiSupRejectsWrongShaMimeMagicAndSizeThroughMultipartEndpoint() throws Exception {
        MerchantApiFixture fixture = insertMerchantApiFixture("merchant-api-sup-negative");
        byte[] validPdf = "%PDF-1.7\ncontent".getBytes(StandardCharsets.US_ASCII);
        byte[] sameSizeDifferentSha = "%PDF-1.7\ncontenT".getBytes(StandardCharsets.US_ASCII);
        byte[] invalidMagic = "not-a-pdf".getBytes(StandardCharsets.US_ASCII);
        byte[] differentSizePdf = "%PDF-1.7\ncontent-longer".getBytes(StandardCharsets.US_ASCII);

        assertMultipartRejected(fixture, validPdf, "application/pdf", sameSizeDifferentSha,
                "application/pdf", "wrong-sha");
        assertMultipartRejected(fixture, validPdf, "application/pdf", validPdf,
                "image/png", "wrong-mime");
        assertMultipartRejected(fixture, invalidMagic, "application/pdf", invalidMagic,
                "application/pdf", "wrong-magic");
        assertMultipartRejected(fixture, validPdf, "application/pdf", differentSizePdf,
                "application/pdf", "wrong-size");
    }

    private String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("missing integration-test environment: " + name);
        }
        return value;
    }

    private String createUploadIntent(MerchantApiFixture fixture, byte[] content, String key) throws Exception {
        return createUploadIntent(fixture, content, "application/pdf", key);
    }

    private String createUploadIntent(MerchantApiFixture fixture, byte[] content, String mime, String key)
            throws Exception {
        String sha = sha256(content);
        String response = mockMvc.perform(post("/api/v1/files/upload-intents")
                        .header("Authorization", auth(fixture))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessPurposeCode\":\"MERCHANT_CERTIFICATION_MATERIAL\","
                                + "\"objectMime\":\"" + mime + "\",\"objectSizeBytes\":" + content.length
                                + ",\"objectSha256\":\"" + sha + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String fileRef = objectMapper.readTree(response).path("data").path("fileRef").asText();
        assertNotNull(fileRef);
        return fileRef;
    }

    private void completeUpload(MerchantApiFixture fixture, String fileRef, String key, byte[] content)
            throws Exception {
        mockMvc.perform(multipart("/api/v1/files/{fileRef}/complete", fileRef)
                        .file(new MockMultipartFile("file", "evidence.pdf", "application/pdf", content))
                        .header("Authorization", auth(fixture))
                        .header("Idempotency-Key", key))
                .andExpect(status().isOk());
    }

    private void assertMultipartRejected(MerchantApiFixture fixture, byte[] intentContent, String intentMime,
                                          byte[] submittedContent, String submittedMime, String key) throws Exception {
        String fileRef = createUploadIntent(fixture, intentContent, intentMime, key + "-intent");
        mockMvc.perform(multipart("/api/v1/files/{fileRef}/complete", fileRef)
                        .file(new MockMultipartFile("file", "evidence", submittedMime, submittedContent))
                        .header("Authorization", auth(fixture))
                        .header("Idempotency-Key", key + "-complete"))
                .andExpect(status().isUnprocessableEntity());
    }

    private void cleanupMerchantApiFixture(MerchantApiFixture fixture) {
        jdbcTemplate.update(
                "DELETE t FROM todo_item t "
                        + "JOIN merchant_certification sc "
                        + "  ON t.source_event_key=CONCAT('MERCHANT_CERTIFICATION:SUBJECT_CERTIFICATION_REVIEW:', sc.certification_ref) "
                        + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?",
                fixture.merchantRef());
        jdbcTemplate.update("DELETE l FROM merchant_certification_material_file_link l "
                + "JOIN merchant_certification_material m ON m.merchant_material_id=l.merchant_material_id "
                + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE sf FROM merchant_material_structured_field sf "
                + "JOIN merchant_certification_material m ON m.merchant_material_id=sf.merchant_material_id "
                + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE tr FROM merchant_certification_state_transition tr "
                + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=tr.certification_id "
                + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE m FROM merchant_certification_material m "
                + "JOIN merchant_certification sc ON sc.cert_kind_code='SUBJECT' AND sc.certification_id=m.certification_id "
                + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE me.merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE sc FROM merchant_certification sc "
                + "JOIN merchant me ON me.merchant_id=sc.merchant_id WHERE sc.cert_kind_code='SUBJECT' AND me.merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE FROM audit_log WHERE actor_account_id=?", fixture.accountId());
        jdbcTemplate.update("DELETE FROM file_metadata WHERE owner_account_id=?", fixture.accountId());
        jdbcTemplate.update("DELETE FROM merchant WHERE merchant_ref=?", fixture.merchantRef());
        jdbcTemplate.update("DELETE FROM auth_refresh_token WHERE account_id=?", fixture.accountId());
        jdbcTemplate.update("DELETE FROM account_role WHERE account_id=?", fixture.accountId());
        jdbcTemplate.update("DELETE FROM user_account WHERE account_id=?", fixture.accountId());
    }

    private String certificationBody(List<String> refs) {
        return "{\"processKindCode\":\"FIRST\",\"agencyProofRequired\":false,\"materials\":["
                + materialJson("MAT-FS-001", refs.get(0)) + "]}";
    }

    private String materialJson(String code, String fileRef) {
        return "{\"materialCode\":\"" + code + "\",\"fileRefs\":[\"" + fileRef + "\"]}";
    }

    private String auth(MerchantApiFixture fixture) {
        return "Bearer " + jwtService.issueAccess(fixture.accountRef(), fixture.familyRef(), Instant.now()).value();
    }

    private String sha256(byte[] value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
    }

    private ApiFixture insertApiFixture() {
        String accountRef = "acct_" + UUID.randomUUID().toString().replace("-", "");
        String familyRef = "fam_" + UUID.randomUUID().toString().replace("-", "");
        String login = "api-sup-" + UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
        jdbcTemplate.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,'ACTIVE',?,?)",
                accountRef, login, "not-used", now, now);
        Long accountId = jdbcTemplate.queryForObject("SELECT account_id FROM user_account WHERE account_ref=?", Long.class, accountRef);
        Long roleId = jdbcTemplate.queryForObject("SELECT role_id FROM business_role WHERE role_code='ORGANIZER_ADMIN'", Long.class);
        jdbcTemplate.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) VALUES (?,?,?,?)",
                accountId, roleId, now.minusMinutes(1), now);
        jdbcTemplate.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",
                "jti_" + UUID.randomUUID().toString().replace("-", ""), familyRef,
                UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""),
                accountId, now, now.plusDays(1), now, now);
        String organizerRef = "org_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.update("INSERT INTO organizer(organizer_ref,display_name,created_by_account_id,version,created_at,updated_at) VALUES(?,?,?,0,?,?)",
                organizerRef, "API-SUP owner scope", accountId, now, now);
        Long organizerId = jdbcTemplate.queryForObject("SELECT organizer_id FROM organizer WHERE organizer_ref=?", Long.class, organizerRef);
        jdbcTemplate.update("INSERT INTO organizer_member (member_ref,organizer_id,account_id,effective_at,is_current,version,granted_by_account_id,created_at,updated_at) VALUES (?,?,?, ?,TRUE,0,?,?,?)",
                "mem_" + UUID.randomUUID().toString().replace("-", ""), organizerId, accountId,
                now.minusMinutes(1), accountId, now, now);
        return new ApiFixture(accountId, accountRef, familyRef, organizerRef);
    }

    private MerchantApiFixture insertMerchantApiFixture(String prefix) {
        String accountRef = "acct_" + UUID.randomUUID().toString().replace("-", "");
        String familyRef = "fam_" + UUID.randomUUID().toString().replace("-", "");
        String login = prefix + "-" + UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
        jdbcTemplate.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,'ACTIVE',?,?)",
                accountRef, login, "not-used", now, now);
        Long accountId = jdbcTemplate.queryForObject("SELECT account_id FROM user_account WHERE account_ref=?", Long.class, accountRef);
        Long roleId = jdbcTemplate.queryForObject("SELECT role_id FROM business_role WHERE role_code='FOOD_MERCHANT'", Long.class);
        jdbcTemplate.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) VALUES (?,?,?,?)",
                accountId, roleId, now.minusMinutes(1), now);
        jdbcTemplate.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",
                "jti_" + UUID.randomUUID().toString().replace("-", ""), familyRef,
                UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""),
                accountId, now, now.plusDays(1), now, now);
        String merchantRef = "mer_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,created_at,updated_at,version) VALUES (?,?,?,?,?,?,?, ?,0)",
                merchantRef, accountId, "FIXED_FOOD_MERCHANT", "API-SUP merchant", "d".repeat(64),
                "REGISTRATION_COMPLETED", now, now);
        return new MerchantApiFixture(accountId, accountRef, familyRef, merchantRef);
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
        String encoded = java.util.Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(bytes);
        return "-----BEGIN " + label + "-----\n" + encoded + "\n-----END " + label + "-----";
    }

    private record ApiFixture(Long accountId, String accountRef, String familyRef, String organizerRef) {
    }

    private record MerchantApiFixture(Long accountId, String accountRef, String familyRef, String merchantRef) {
    }
}
