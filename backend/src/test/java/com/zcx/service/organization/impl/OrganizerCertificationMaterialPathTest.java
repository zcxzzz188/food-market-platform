package com.zcx.service.organization.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.web.RequestIdContext;
import com.zcx.controller.organization.OrganizerCertificationController;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationMaterial;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.file.FileMetadataMapper;
import com.zcx.mapper.organization.OrganizerCertificationCaseMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.mapper.organization.OrganizerCertificationHistoryMapper;
import com.zcx.mapper.organization.OrganizerCertificationMaterialMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.audit.impl.RequiredAuditServiceImpl;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import com.zcx.service.objectstorage.S3CompatibleObjectStore;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 材料原件访问必须先完成授权和必需审计，再进入对象读取。 */
class OrganizerCertificationMaterialPathTest {

    private static final String ORGANIZER_REF = "org_0123456789abcdef0123456789abcdef";
    private static final String MATERIAL_REF = "mat_0123456789abcdef0123456789abcdef";
    private static final String OBJECT_REF = "obj_0123456789abcdef0123456789abcdef";
    private static final Long ACCOUNT_ID = 7L;
    private static final SecurityPrincipal PRINCIPAL = new SecurityPrincipal(
            ACCOUNT_ID, "acct_0123456789abcdef0123456789abcdef", "fam_0123456789abcdef0123456789abcdef");

    private ScopeGuard scopeGuard;
    private OrganizerMapper organizerMapper;
    private OrganizerCertificationCurrentMapper currentMapper;
    private OrganizerCertificationCaseMapper caseMapper;
    private OrganizerCertificationMaterialMapper materialMapper;
    private OrganizerCertificationHistoryMapper historyMapper;
    private IdempotencyGuard idempotencyGuard;
    private AuditLogMapper auditLogMapper;
    private TodoService todoService;
    private PostCommitSupportService postCommitSupportService;
    private ObjectProvider<PrivateObjectStore> objectStoreProvider;
    private ObjectProvider<com.zcx.service.organization.OrganizerCertificationService> serviceProvider;
    private PrivateObjectStore objectStore;
    private OrganizerCertificationServiceImpl service;
    private OrganizerCertificationController controller;
    private Organizer organizer;
    private OrganizerCertificationMaterial material;
    private AtomicReference<AuditLog> auditRecord;

    @BeforeEach
    void setUp() {
        scopeGuard = mock(ScopeGuard.class);
        organizerMapper = mock(OrganizerMapper.class);
        currentMapper = mock(OrganizerCertificationCurrentMapper.class);
        caseMapper = mock(OrganizerCertificationCaseMapper.class);
        materialMapper = mock(OrganizerCertificationMaterialMapper.class);
        historyMapper = mock(OrganizerCertificationHistoryMapper.class);
        idempotencyGuard = mock(IdempotencyGuard.class);
        auditLogMapper = mock(AuditLogMapper.class);
        todoService = mock(TodoService.class);
        postCommitSupportService = mock(PostCommitSupportService.class);
        objectStore = mock(PrivateObjectStore.class);
        auditRecord = new AtomicReference<>();
        when(auditLogMapper.insert(any(AuditLog.class))).thenAnswer(invocation -> {
            auditRecord.set(invocation.getArgument(0));
            return 1;
        });
        @SuppressWarnings("unchecked")
        ObjectProvider<PrivateObjectStore> storeProvider = (ObjectProvider<PrivateObjectStore>) mock(ObjectProvider.class);
        objectStoreProvider = storeProvider;
        when(objectStoreProvider.getIfAvailable()).thenReturn(objectStore);
        RequiredAuditService requiredAuditService = new RequiredAuditServiceImpl(
                auditLogMapper, new ExternalRefGenerator(), mock(com.zcx.mapper.audit.IdempotencyRecordMapper.class));
        service = new OrganizerCertificationServiceImpl(scopeGuard, organizerMapper, currentMapper, caseMapper,
                materialMapper, historyMapper, mock(FileMetadataMapper.class), idempotencyGuard, requiredAuditService,
                auditLogMapper, todoService, postCommitSupportService, new ExternalRefGenerator(), new ObjectMapper(),
                objectStoreProvider);
        @SuppressWarnings("unchecked")
        ObjectProvider<com.zcx.service.organization.OrganizerCertificationService> provider =
                (ObjectProvider<com.zcx.service.organization.OrganizerCertificationService>) mock(ObjectProvider.class);
        serviceProvider = provider;
        when(serviceProvider.getIfAvailable()).thenReturn(service);

        controller = new OrganizerCertificationController();
        inject(controller, "serviceProvider", serviceProvider);
        inject(controller, "objectStoreProvider", objectStoreProvider);
        inject(controller, "objectMapper", new ObjectMapper());
        inject(controller, "validator", mock(Validator.class));

        ScopeGuard.RoleContext roleContext = new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN,
                List.of(), List.of());
        when(scopeGuard.resolveApprovedRole(ACCOUNT_ID)).thenReturn(roleContext);
        organizer = new Organizer();
        organizer.setId(11L);
        organizer.setOrganizerRef(ORGANIZER_REF);
        when(organizerMapper.selectByRef(ORGANIZER_REF)).thenReturn(organizer);
        material = new OrganizerCertificationMaterial();
        material.setMaterialRef(MATERIAL_REF);
        material.setObjectRef(OBJECT_REF);
        material.setObjectMime("application/pdf");
        material.setObjectSizeBytes(32L);
        when(materialMapper.selectByRefAndOrganizer(MATERIAL_REF, ORGANIZER_REF)).thenReturn(material);
    }

    @AfterEach
    void clearRequestId() {
        RequestIdContext.clear();
    }

    @Test
    void authorizedMaterialAuditsAssociationsBeforeControllerReadsObject() throws IOException {
        byte[] content = "%PDF-1.4 synthetic-material".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(objectStore.read(OBJECT_REF)).thenReturn(new PrivateObjectStore.StoredObject(
                OBJECT_REF, "application/pdf", content.length, null,
                new java.io.ByteArrayInputStream(content)));
        RequestIdContext.set("req-material-authorized");

        ResponseEntity<InputStreamResource> response = controller.material(PRINCIPAL, ORGANIZER_REF, MATERIAL_REF);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("no-store", response.getHeaders().getFirst("Cache-Control"));
        try (InputStream input = response.getBody().getInputStream()) {
            assertArrayEquals(content, input.readAllBytes());
        }
        verify(objectStore).read(OBJECT_REF);
        AuditLog audit = auditRecord.get();
        assertNotNull(audit);
        assertEquals(ACCOUNT_ID, audit.getActorAccountId());
        assertEquals(organizer.getId(), audit.getOrganizerId());
        assertEquals(MATERIAL_REF, audit.getTargetRef());
        assertEquals(OBJECT_REF, audit.getResultResourceRef());
        assertEquals("SUCCESS", audit.getResultCode());
        assertEquals("req-material-authorized", audit.getRequestId());
    }

    @Test
    void auditFailureMapsToMaterialAuditUnavailableAndBlocksObjectRead() {
        when(auditLogMapper.insert(any(AuditLog.class))).thenReturn(0);
        RequestIdContext.set("req-material-audit-failure");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> controller.material(PRINCIPAL, ORGANIZER_REF, MATERIAL_REF));

        assertEquals(ErrorCode.MATERIAL_ACCESS_AUDIT_UNAVAILABLE, exception.getErrorCode());
        verify(objectStore, never()).read(anyString());
    }

    @Test
    void organizerStaffCannotReadMaterialObject() {
        when(scopeGuard.resolveApprovedRole(ACCOUNT_ID)).thenReturn(new ScopeGuard.RoleContext(
                null, RoleCodes.ORGANIZER_STAFF, List.of(), List.of()));
        RequestIdContext.set("req-material-unauthorized");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> controller.material(PRINCIPAL, ORGANIZER_REF, MATERIAL_REF));

        assertEquals(ErrorCode.FORBIDDEN, exception.getErrorCode());
        verify(objectStore, never()).read(anyString());
        verify(materialMapper, never()).selectByRefAndOrganizer(anyString(), anyString());
    }

    @Test
    void authorizedMaterialPathReadsSyntheticObjectFromRealMinioWhenConfigured() throws IOException {
        String endpoint = System.getProperty("review.minio.endpoint", System.getenv().getOrDefault("APP_OBJECT_STORAGE_ENDPOINT", ""));
        String bucket = System.getProperty("review.minio.bucket", System.getenv().getOrDefault("APP_OBJECT_STORAGE_BUCKET", ""));
        String accessKey = System.getProperty("review.minio.access-key", System.getenv().getOrDefault("APP_OBJECT_STORAGE_ACCESS_KEY", ""));
        String secretKey = System.getProperty("review.minio.secret-key", System.getenv().getOrDefault("APP_OBJECT_STORAGE_SECRET_KEY", ""));
        String region = System.getProperty("review.minio.region", "us-east-1");
        Assumptions.assumeTrue(!endpoint.isBlank() && !bucket.isBlank()
                && !accessKey.isBlank() && !secretKey.isBlank(),
                "real MinIO material-path properties are not configured");

        S3CompatibleObjectStore realStore = new S3CompatibleObjectStore(
                endpoint, bucket, accessKey, secretKey, region);
        byte[] content = "%PDF-1.4 synthetic-real-minio-material".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        realStore.put(OBJECT_REF, content, "application/pdf");
        when(objectStoreProvider.getIfAvailable()).thenReturn(realStore);
        RequestIdContext.set("req-material-real-minio");
        try {
            ResponseEntity<InputStreamResource> response = controller.material(PRINCIPAL, ORGANIZER_REF, MATERIAL_REF);
            try (InputStream input = response.getBody().getInputStream()) {
                assertArrayEquals(content, input.readAllBytes());
            }
            AuditLog audit = auditRecord.get();
            assertNotNull(audit);
            assertEquals(organizer.getId(), audit.getOrganizerId());
            assertEquals(MATERIAL_REF, audit.getTargetRef());
            assertEquals(OBJECT_REF, audit.getResultResourceRef());
            assertEquals("req-material-real-minio", audit.getRequestId());
        } finally {
            try {
                realStore.delete(OBJECT_REF);
            } catch (RuntimeException ignored) {
                // Cleanup must not hide the material-path assertion result.
            }
        }
    }

    private void inject(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}
