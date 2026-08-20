package com.zcx.service.organization.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.organization.CertificationMaterialRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationDecisionRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationSubmissionRequest;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCase;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.organization.OrganizerCertificationCaseMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.mapper.organization.OrganizerCertificationHistoryMapper;
import com.zcx.mapper.organization.OrganizerCertificationMaterialMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrganizerCertificationCorrectionTest {

    private static final String ORGANIZER_REF = "org_0123456789abcdef0123456789abcdef";
    private static final String CASE_REF = "case_0123456789abcdef0123456789abcdef";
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
    private RequiredAuditService requiredAuditService;
    private AuditLogMapper auditLogMapper;
    private TodoService todoService;
    private PostCommitSupportService postCommitSupportService;
    private ObjectProvider<PrivateObjectStore> objectStoreProvider;
    private OrganizerCertificationServiceImpl service;
    private Organizer organizer;
    private OrganizerCertificationCurrent current;
    private OrganizerCertificationCase certificationCase;
    private ScopeGuard.RoleContext roleContext;

    @BeforeEach
    void setUp() {
        scopeGuard = mock(ScopeGuard.class);
        organizerMapper = mock(OrganizerMapper.class);
        currentMapper = mock(OrganizerCertificationCurrentMapper.class);
        caseMapper = mock(OrganizerCertificationCaseMapper.class);
        materialMapper = mock(OrganizerCertificationMaterialMapper.class);
        historyMapper = mock(OrganizerCertificationHistoryMapper.class);
        idempotencyGuard = mock(IdempotencyGuard.class);
        requiredAuditService = mock(RequiredAuditService.class);
        auditLogMapper = mock(AuditLogMapper.class);
        todoService = mock(TodoService.class);
        postCommitSupportService = mock(PostCommitSupportService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PrivateObjectStore> provider = (ObjectProvider<PrivateObjectStore>) mock(ObjectProvider.class);
        objectStoreProvider = provider;
        service = new OrganizerCertificationServiceImpl(scopeGuard, organizerMapper, currentMapper, caseMapper,
                materialMapper, historyMapper, idempotencyGuard, requiredAuditService, auditLogMapper, todoService,
                postCommitSupportService, new ExternalRefGenerator(), new ObjectMapper(),
                objectStoreProvider);

        roleContext = new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of());
        when(scopeGuard.resolveApprovedRole(ACCOUNT_ID)).thenReturn(roleContext);
        organizer = new Organizer();
        organizer.setId(11L);
        organizer.setOrganizerRef(ORGANIZER_REF);
        when(organizerMapper.selectByRef(ORGANIZER_REF)).thenReturn(organizer);

        current = new OrganizerCertificationCurrent();
        current.setOrganizerRef(ORGANIZER_REF);
        current.setCurrentEffectStatus("APPROVED_VALID");
        current.setCurrentCertificationRef("cert_0123456789abcdef0123456789abcdef");
        current.setCurrentCaseRef(CASE_REF);
        current.setCurrentValidFrom(LocalDateTime.of(2026, 8, 1, 10, 0));
        current.setCurrentValidUntil(LocalDateTime.of(2027, 8, 1, 10, 0));
        current.setProcessKind("NORMAL_UPDATE");
        current.setProcessStatus("IN_REVIEW");
        current.setVersion(4L);
        when(currentMapper.selectByOrganizerRefForUpdate(ORGANIZER_REF)).thenReturn(current);
        when(currentMapper.selectByOrganizerRef(ORGANIZER_REF)).thenReturn(current);
        when(materialMapper.listByCase(anyString())).thenReturn(List.of());

        certificationCase = new OrganizerCertificationCase();
        certificationCase.setCaseRef(CASE_REF);
        certificationCase.setOrganizerRef(ORGANIZER_REF);
        certificationCase.setCaseKind("NORMAL_UPDATE");
        certificationCase.setCaseStatus("UNDER_REVIEW");
        certificationCase.setCurrentProcess(true);
        certificationCase.setVersion(2L);
        when(caseMapper.selectByRefAndOrganizerForUpdate(CASE_REF, ORGANIZER_REF)).thenReturn(certificationCase);
        when(caseMapper.insert(any(OrganizerCertificationCase.class))).thenReturn(1);
        when(caseMapper.update(any(OrganizerCertificationCase.class), anyLong())).thenReturn(1);
        when(currentMapper.update(any(OrganizerCertificationCurrent.class), anyLong())).thenReturn(1);
        when(historyMapper.insert(any())).thenReturn(1);
        when(todoService.createRequired(any())).thenReturn("todo_0123456789abcdef0123456789abcdef");
        AuditLog audit = new AuditLog();
        audit.setAuditRef("audit_0123456789abcdef0123456789abcdef");
        when(auditLogMapper.selectRecentIdempotency(anyString(), anyString(), any(LocalDateTime.class)))
                .thenReturn(audit);
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("ORG_CERT_DECIDE:" + ORGANIZER_REF, "key_hash",
                        "request_fingerprint", false, null));
    }

    @Test
    void correctionRequiredPreservesEffectAndMovesProcessIntoCorrection() {
        OrganizerCertificationDecisionRequest request = decision("CORRECTION_REQUIRED");

        ServiceResult<?> result = service.decide(PRINCIPAL, ORGANIZER_REF, request, "idem-1");

        assertFalse(result.replayed());
        assertEquals("APPROVED_VALID", current.getCurrentEffectStatus());
        assertEquals("cert_0123456789abcdef0123456789abcdef", current.getCurrentCertificationRef());
        assertEquals(LocalDateTime.of(2026, 8, 1, 10, 0), current.getCurrentValidFrom());
        assertEquals(LocalDateTime.of(2027, 8, 1, 10, 0), current.getCurrentValidUntil());
        assertEquals("CORRECTION_REQUIRED", current.getProcessStatus());
        assertEquals("CORRECTION_REQUIRED", certificationCase.getCaseStatus());
        assertTrue(certificationCase.isCurrentProcess());
        assertEquals("CORRECTION_REQUIRED", certificationCase.getDecisionCode());
        assertEquals("请补正平台联系人材料", certificationCase.getDecisionReason());
        assertNotNull(certificationCase.getDecidedAt());
        verify(todoService).createRequired(argThat(command ->
                "ORGANIZER_CERTIFICATION_REVIEW".equals(command.todoTypeCode())
                        && CASE_REF.equals(command.sourceEventKey())));
        verify(requiredAuditService).record(argThat(event ->
                "CORRECTION_REQUIRED".equals(event.reasonCode())));
        verify(postCommitSupportService).schedule(any(PostCommitSupportService.CommittedEvent.class));
    }

    @Test
    void correctionDecisionRejectsValidityDates() {
        OrganizerCertificationDecisionRequest request = decision("CORRECTION_REQUIRED");
        request.setValidFrom(LocalDateTime.of(2026, 8, 19, 10, 0));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.decide(PRINCIPAL, ORGANIZER_REF, request, "idem-1"));

        assertEquals("VALIDATION_FAILED", exception.getErrorCode().name());
        verify(organizerMapper, never()).selectByRef(anyString());
        verify(currentMapper, never()).update(any(), anyLong());
    }

    @Test
    void correctionDecisionRequiresCurrentInReviewProcess() {
        current.setProcessStatus("CORRECTION_REQUIRED");
        certificationCase.setCaseStatus("CORRECTION_REQUIRED");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.decide(PRINCIPAL, ORGANIZER_REF, decision("CORRECTION_REQUIRED"), "idem-1"));

        assertEquals("CERTIFICATION_CASE_NOT_DECIDABLE", exception.getErrorCode().name());
        verify(currentMapper, never()).update(any(), anyLong());
        verify(todoService, never()).createRequired(any());
    }

    @Test
    void staleDecisionVersionIsRejectedBeforeCaseMutation() {
        OrganizerCertificationDecisionRequest request = decision("CORRECTION_REQUIRED");
        request.setExpectedVersion(3L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.decide(PRINCIPAL, ORGANIZER_REF, request, "idem-1"));

        assertEquals("CONCURRENCY_CONFLICT", exception.getErrorCode().name());
        verify(caseMapper, never()).update(any(), anyLong());
        verify(todoService, never()).createRequired(any());
    }

    @Test
    void correctionSubmissionCreatesNewInReviewCaseAndPreservesEffect() {
        PrivateObjectStore objectStore = mock(PrivateObjectStore.class);
        when(objectStoreProvider.getIfAvailable()).thenReturn(objectStore);
        String objectRef = "obj_0123456789abcdef0123456789abcdef";
        when(objectStore.head(objectRef)).thenReturn(new PrivateObjectStore.StoredObject(
                objectRef, "application/pdf", 1L, "a".repeat(64), null));
        when(scopeGuard.requireOrganizerAdmin(PRINCIPAL, ORGANIZER_REF))
                .thenReturn(new ScopeGuard.OrganizerScope(roleContext, organizer, new OrganizerMember()));
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("ORG_CERT_SUBMIT:" + ORGANIZER_REF + ":CORRECTION",
                        "key_hash", "request_fingerprint", false, null));
        OrganizerCertificationCase sourceCase = certificationCase;
        sourceCase.setCaseStatus("CORRECTION_REQUIRED");
        sourceCase.setCurrentProcess(true);
        sourceCase.setVersion(2L);
        current.setProcessStatus("CORRECTION_REQUIRED");
        current.setProcessKind("NORMAL_UPDATE");

        CertificationMaterialRequest material = new CertificationMaterialRequest();
        material.setMaterialCode("MAT-ORG-001");
        material.setObjectRef(objectRef);
        OrganizerCertificationSubmissionRequest request = new OrganizerCertificationSubmissionRequest();
        request.setExpectedVersion(4L);
        request.setSourceCaseRef(CASE_REF);
        request.setMaterials(List.of(material));
        when(materialMapper.selectMaxVersion(anyString(), eq("MAT-ORG-001"))).thenReturn(0L);

        ServiceResult<?> result = service.submit(PRINCIPAL, ORGANIZER_REF, "CORRECTION", request,
                List.of(), "idem-submit");

        assertFalse(result.replayed());
        assertEquals("APPROVED_VALID", current.getCurrentEffectStatus());
        assertEquals("CORRECTION", current.getProcessKind());
        assertEquals("IN_REVIEW", current.getProcessStatus());
        assertEquals("CLOSED", sourceCase.getCaseStatus());
        assertFalse(sourceCase.isCurrentProcess());
        verify(caseMapper).insert(argThat(item -> "CORRECTION".equals(item.getCaseKind())
                && "SUBMITTED".equals(item.getCaseStatus())
                && item.isCurrentProcess() && CASE_REF.equals(item.getSourceCaseRef())));
    }

    @Test
    void correctionSubmissionRejectsAReadyOrClosedSourceCase() {
        when(scopeGuard.requireOrganizerAdmin(PRINCIPAL, ORGANIZER_REF))
                .thenReturn(new ScopeGuard.OrganizerScope(roleContext, organizer, new OrganizerMember()));
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("ORG_CERT_SUBMIT:" + ORGANIZER_REF + ":CORRECTION",
                        "key_hash", "request_fingerprint", false, null));
        current.setProcessStatus("CORRECTION_REQUIRED");
        certificationCase.setCaseStatus("UNDER_REVIEW");
        CertificationMaterialRequest material = new CertificationMaterialRequest();
        material.setMaterialCode("MAT-ORG-001");
        OrganizerCertificationSubmissionRequest request = new OrganizerCertificationSubmissionRequest();
        request.setExpectedVersion(4L);
        request.setSourceCaseRef(CASE_REF);
        request.setMaterials(List.of(material));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.submit(PRINCIPAL, ORGANIZER_REF, "CORRECTION", request, List.of(), "idem-submit"));

        assertEquals("CERTIFICATION_CORRECTION_NOT_ALLOWED", exception.getErrorCode().name());
        verify(caseMapper, never()).insert(any(OrganizerCertificationCase.class));
        verify(currentMapper, never()).update(any(), anyLong());
    }

    private OrganizerCertificationDecisionRequest decision(String code) {
        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(CASE_REF);
        request.setExpectedVersion(4L);
        request.setDecisionCode(code);
        request.setReason("请补正平台联系人材料");
        return request;
    }
}
