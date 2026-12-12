package com.zcx.service.organization.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.organization.CertificationMaterialRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationDecisionRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationHistoryQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationInvalidationRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationSubmissionRequest;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCase;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.entity.organization.OrganizerCertificationHistory;
import com.zcx.domain.entity.organization.OrganizerCertificationMaterial;
import com.zcx.domain.vo.organization.OrganizerCertificationViews;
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
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.ObjectStoreException;
import com.zcx.service.objectstorage.PrivateObjectStore;
import com.zcx.service.organization.StructuredFactsRegistry;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 组织认证服务；效力、案件过程和对象访问审计分别落在 MySQL 事实链上。 */
@Service
@Lazy
public class OrganizerCertificationServiceImpl implements com.zcx.service.organization.OrganizerCertificationService {

    private static final Set<String> MATERIAL_CODES = Set.of("MAT-ORG-001", "MAT-ORG-002", "MAT-ORG-003");
    private static final Set<String> MIME_TYPES = Set.of("application/pdf", "image/jpeg", "image/png");

    private final ScopeGuard scopeGuard;
    private final OrganizerMapper organizerMapper;
    private final OrganizerCertificationCurrentMapper currentMapper;
    private final OrganizerCertificationCaseMapper caseMapper;
    private final OrganizerCertificationMaterialMapper materialMapper;
    private final OrganizerCertificationHistoryMapper historyMapper;
    private final FileMetadataMapper fileMetadataMapper;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final AuditLogMapper auditLogMapper;
    private final TodoService todoService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<PrivateObjectStore> objectStoreProvider;
    @Autowired
    public OrganizerCertificationServiceImpl(
            ScopeGuard scopeGuard,
            OrganizerMapper organizerMapper,
            OrganizerCertificationCurrentMapper currentMapper,
            OrganizerCertificationCaseMapper caseMapper,
            OrganizerCertificationMaterialMapper materialMapper,
            OrganizerCertificationHistoryMapper historyMapper,
            FileMetadataMapper fileMetadataMapper,
            IdempotencyGuard idempotencyGuard,
            RequiredAuditService requiredAuditService,
            AuditLogMapper auditLogMapper,
            TodoService todoService,
            PostCommitSupportService postCommitSupportService,
            ExternalRefGenerator externalRefGenerator,
            ObjectMapper objectMapper,
            ObjectProvider<PrivateObjectStore> objectStoreProvider) {
        this.scopeGuard = scopeGuard;
        this.organizerMapper = organizerMapper;
        this.currentMapper = currentMapper;
        this.caseMapper = caseMapper;
        this.materialMapper = materialMapper;
        this.historyMapper = historyMapper;
        this.fileMetadataMapper = fileMetadataMapper;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.auditLogMapper = auditLogMapper;
        this.todoService = todoService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
        this.objectMapper = objectMapper;
        this.objectStoreProvider = objectStoreProvider;
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerCertificationViews.GovernanceListVO listGovernance(
            SecurityPrincipal principal, OrganizerCertificationQueryDTO query) {
        requirePlatformGovernance(principal);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<com.zcx.domain.query.organization.OrganizerCertificationGovernanceRecord> rows =
                currentMapper.listGovernance(query.getCertificationStatus(), query.getProcessKind(),
                        query.getProcessStatus());
        PageInfo<com.zcx.domain.query.organization.OrganizerCertificationGovernanceRecord> page =
                new PageInfo<>(rows);
        return new OrganizerCertificationViews.GovernanceListVO(rows.stream().map(row ->
                new OrganizerCertificationViews.GovernanceEntry(
                row.getOrganizerRef(), row.getDisplayName(), row.getCurrentEffectStatus(),
                row.getCurrentCertificationRef(), row.getCurrentCaseRef(), row.getCurrentValidFrom(),
                row.getCurrentValidUntil(), row.getProcessKind(), row.getProcessStatus(),
                value(row.getVersion()))).toList(), page.getTotal(), page.getPageNum(), page.getPageSize(),
                page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerCertificationViews.Certification get(SecurityPrincipal principal, String organizerRef) {
        authorizeRead(principal, organizerRef);
        return toView(organizerRef);
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerCertificationViews.HistoryListVO history(SecurityPrincipal principal,
                                                              String organizerRef,
                                                              OrganizerCertificationHistoryQueryDTO query) {
        authorizeRead(principal, organizerRef);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<OrganizerCertificationHistory> rows = historyMapper.listByOrganizer(organizerRef);
        PageInfo<OrganizerCertificationHistory> page = new PageInfo<>(rows);
        List<OrganizerCertificationViews.HistoryEntry> views = rows.stream().map(row ->
                new OrganizerCertificationViews.HistoryEntry(row.getHistoryRef(), row.getOrganizerRef(),
                        row.getCaseRef(), row.getFromEffectStatus(), row.getToEffectStatus(),
                        row.getReasonCode(), row.getReasonText(), row.getOccurredAt(), row.getAuditRef())).toList();
        return new OrganizerCertificationViews.HistoryListVO(views, page.getTotal(), page.getPageNum(),
                page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional
    public ServiceResult<OrganizerCertificationViews.Certification> submit(
            SecurityPrincipal principal,
            String organizerRef,
            String caseKind,
            OrganizerCertificationSubmissionRequest request,
            List<MaterialUpload> uploads,
            String idempotencyKey) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        if (!Set.of("FIRST", "CORRECTION", "NORMAL_UPDATE", "REAUTHENTICATION").contains(caseKind)) {
            throw ApiExceptions.validation("认证过程类型无效。");
        }
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "ORG_CERT_SUBMIT:" + organizerRef + ":" + caseKind,
                idempotencyKey, fingerprint(caseKind, request, uploads));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(organizerRef), true);
        }

        OrganizerCertificationCurrent current = currentMapper.selectByOrganizerRefForUpdate(organizerRef);
        long expectedVersion = value(request.getExpectedVersion());
        if (current == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        if (value(current.getVersion()) != expectedVersion) {
            throw ApiExceptions.concurrencyConflict();
        }
        validateSubmissionState(current, caseKind, request.getSourceCaseRef());
        validateCorrectionSourceCase(organizerRef, caseKind, request.getSourceCaseRef());
        validateMaterials(request.getMaterials(), caseKind);

        String previousCaseRef = current.getCurrentCaseRef();
        closeCurrentCaseIfPresent(organizerRef, previousCaseRef);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        OrganizerCertificationCase certificationCase = new OrganizerCertificationCase();
        certificationCase.setCaseRef(externalRefGenerator.generate("case"));
        certificationCase.setOrganizerRef(organizerRef);
        certificationCase.setCaseKind(caseKind);
        certificationCase.setCaseStatus("CORRECTION".equals(caseKind) ? "SUBMITTED" : "UNDER_REVIEW");
        certificationCase.setCurrentProcess(true);
        certificationCase.setSubmittedByAccountRef(principal.accountRef());
        certificationCase.setSubmittedAt(now);
        certificationCase.setSourceCaseRef(request.getSourceCaseRef());
        certificationCase.setVersion(0L);
        if (caseMapper.insert(certificationCase) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }

        List<String> objectRefsToDelete = new ArrayList<>();
        try {
            for (CertificationMaterialRequest materialRequest : request.getMaterials()) {
                ResolvedMaterialObject stored = storeOrResolve(materialRequest, uploads,
                        objectRefsToDelete, principal, organizerRef, now);
                OrganizerCertificationMaterial material = toMaterial(materialRequest, certificationCase,
                        principal, now, stored);
                materialMapper.insert(material);
            }

            String fromEffect = current.getCurrentEffectStatus();
            current.setCurrentCaseRef(certificationCase.getCaseRef());
            current.setProcessKind(caseKind);
            current.setProcessStatus("IN_REVIEW");
            current.setVersion(expectedVersion + 1);
            current.setUpdatedAt(now);
            if (currentMapper.update(current, expectedVersion) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            String auditRef = recordAudit(idempotency, new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(),
                    roleCode(principal), scope.organizer().getId(), null,
                    "ORGANIZER_CERTIFICATION_SUBMITTED", "ORGANIZER_CERTIFICATION_CASE",
                    certificationCase.getCaseRef(), "SUCCESS", "SUBMITTED", request.getCorrectionNote(),
                    idempotency.scope(), idempotency.keyHash(), idempotency.requestFingerprint(),
                    "ORGANIZER_CERTIFICATION_CASE", certificationCase.getCaseRef(), now));
            appendHistory(organizerRef, certificationCase.getCaseRef(), fromEffect, fromEffect,
                    "SUBMITTED", request.getCorrectionNote(), principal.accountRef(), now,
                    current.getVersion(), auditRef);
            Long platformAdminAccountId = organizerMapper.selectPlatformAdminAccountId(now);
            if (platformAdminAccountId == null) {
                throw ApiExceptions.requiredTodoUnavailable();
            }
            todoService.createRequired(new TodoService.TodoCommand(platformAdminAccountId, scope.organizer().getId(),
                    null, certificationCase.getCaseRef(), "ORGANIZER_CERTIFICATION_REVIEW",
                    "组织资质待审核", "请完成组织资质案件的审核或补正处理。", null));
            scheduleNotification(platformAdminAccountId, principal.accountId(), scope.organizer().getId(),
                    certificationCase.getCaseRef(), "组织资质待审核", "主办组织已提交认证材料，案件已进入待审核状态。");
            return new ServiceResult<>(toView(organizerRef), false);
        } catch (RuntimeException exception) {
            deleteUploadedObjects(objectRefsToDelete);
            throw exception;
        }
    }

    @Override
    @Transactional
    public ServiceResult<OrganizerCertificationViews.Certification> decide(
            SecurityPrincipal principal,
            String organizerRef,
            OrganizerCertificationDecisionRequest request,
            String idempotencyKey) {
        requirePlatformAdmin(principal);
        validateDecisionRequest(request);
        Organizer organizer = requireOrganizer(organizerRef);
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "ORG_CERT_DECIDE:" + organizerRef, idempotencyKey, fingerprint("DECIDE", request, List.of()));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(organizerRef), true);
        }
        OrganizerCertificationCurrent current = currentMapper.selectByOrganizerRefForUpdate(organizerRef);
        if (current == null || value(current.getVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        OrganizerCertificationCase certificationCase = caseMapper.selectByRefAndOrganizerForUpdate(
                request.getCaseRef(), organizerRef);
        if (certificationCase == null || !certificationCase.isCurrentProcess()
                || !"IN_REVIEW".equals(current.getProcessStatus())
                || !Set.of("SUBMITTED", "UNDER_REVIEW")
                .contains(certificationCase.getCaseStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_NOT_DECIDABLE");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String oldEffect = current.getCurrentEffectStatus();
        boolean approved = "APPROVED".equals(request.getDecisionCode());
        boolean correctionRequired = "CORRECTION_REQUIRED".equals(request.getDecisionCode());
        String newEffect = correctionRequired ? oldEffect
                : (approved ? "APPROVED_VALID" : rejectedEffect(current, certificationCase));
        boolean preserveExistingValidity = !approved
                && "NORMAL_UPDATE".equals(certificationCase.getCaseKind())
                && "APPROVED_VALID".equals(oldEffect);
        if (!correctionRequired) {
            current.setCurrentEffectStatus(newEffect);
            current.setCurrentCertificationRef(approved ? externalRefGenerator.generate("cert")
                    : current.getCurrentCertificationRef());
            current.setCurrentValidFrom(approved
                    ? (request.getValidFrom() == null ? now : request.getValidFrom())
                    : (preserveExistingValidity ? current.getCurrentValidFrom() : null));
            current.setCurrentValidUntil(approved
                    ? request.getValidUntil()
                    : (preserveExistingValidity ? current.getCurrentValidUntil() : null));
            current.setProcessStatus("CLOSED");
        } else {
            current.setProcessStatus("CORRECTION_REQUIRED");
        }
        current.setVersion(value(current.getVersion()) + 1);
        current.setUpdatedAt(now);
        certificationCase.setCaseStatus(correctionRequired ? "CORRECTION_REQUIRED"
                : (approved ? "APPROVED" : "REJECTED"));
        certificationCase.setCurrentProcess(correctionRequired);
        certificationCase.setDecidedByAccountRef(principal.accountRef());
        certificationCase.setDecisionCode(request.getDecisionCode());
        certificationCase.setDecisionReason(request.getReason());
        certificationCase.setDecidedAt(now);
        long expectedCaseVersion = value(certificationCase.getVersion());
        certificationCase.setVersion(expectedCaseVersion + 1);
        if (caseMapper.update(certificationCase, expectedCaseVersion) != 1
                || currentMapper.update(current, request.getExpectedVersion()) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                organizer.getId(), null, "ORGANIZER_CERTIFICATION_DECIDED", "ORGANIZER_CERTIFICATION_CASE",
                request.getCaseRef(), "SUCCESS", request.getDecisionCode(), request.getReason(),
                idempotency.scope(), idempotency.keyHash(), idempotency.requestFingerprint(),
                "ORGANIZER_CERTIFICATION_CASE", request.getCaseRef(), now));
        appendHistory(organizerRef, request.getCaseRef(), oldEffect, newEffect, request.getDecisionCode(),
                request.getReason(), principal.accountRef(), now, current.getVersion(), auditRef);
        Long organizerAdminAccountId = organizerMapper.selectOrganizerAdminAccountId(
                organizer.getId(), certificationCase.getSubmittedByAccountRef(), now);
        if (correctionRequired) {
            if (organizerAdminAccountId == null) {
                throw ApiExceptions.requiredTodoUnavailable();
            }
            todoService.createRequired(new TodoService.TodoCommand(organizerAdminAccountId, organizer.getId(), null,
                    request.getCaseRef(), "ORGANIZER_CERTIFICATION_REVIEW", "组织资质待补正",
                    "请补正认证材料后重新提交审核。", null));
        }
        if (organizerAdminAccountId != null) {
            scheduleNotification(organizerAdminAccountId, principal.accountId(), organizer.getId(),
                    request.getCaseRef(),
                    correctionRequired ? "组织资质需要补正" : "组织资质结论已登记",
                    correctionRequired ? "平台管理员已要求补正认证材料。"
                            : "平台管理员已完成组织资质案件结论。");
        }
        return new ServiceResult<>(toView(organizerRef), false);
    }

    @Override
    @Transactional
    public ServiceResult<OrganizerCertificationViews.Certification> invalidate(
            SecurityPrincipal principal,
            String organizerRef,
            OrganizerCertificationInvalidationRequest request,
            String idempotencyKey) {
        requirePlatformAdmin(principal);
        Organizer organizer = requireOrganizer(organizerRef);
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "ORG_CERT_INVALIDATE:" + organizerRef, idempotencyKey, fingerprint("INVALIDATE", request, List.of()));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(organizerRef), true);
        }
        OrganizerCertificationCurrent current = currentMapper.selectByOrganizerRefForUpdate(organizerRef);
        if (current == null || value(current.getVersion()) != value(request.getExpectedVersion())
                || !"APPROVED_VALID".equals(current.getCurrentEffectStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_NOT_VALID_FOR_INVALIDATION");
        }
        LocalDateTime now = request.getOccurredAt() == null ? LocalDateTime.now(ZoneOffset.UTC) : request.getOccurredAt();
        String oldEffect = current.getCurrentEffectStatus();
        current.setCurrentEffectStatus("INVALIDATED");
        current.setCurrentValidUntil(now);
        current.setProcessStatus("CLOSED");
        current.setVersion(value(current.getVersion()) + 1);
        current.setUpdatedAt(now);
        if (currentMapper.update(current, request.getExpectedVersion()) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                organizer.getId(), null, "ORGANIZER_CERTIFICATION_INVALIDATED", "ORGANIZER", organizerRef,
                "SUCCESS", request.getReasonCode(), request.getReason(), idempotency.scope(),
                idempotency.keyHash(), idempotency.requestFingerprint(), "ORGANIZER", organizerRef, now));
        appendHistory(organizerRef, current.getCurrentCaseRef(), oldEffect, "INVALIDATED",
                request.getReasonCode(), request.getReason(), principal.accountRef(), now, current.getVersion(), auditRef);
        return new ServiceResult<>(toView(organizerRef), false);
    }

    @Override
    @Transactional
    public MaterialAccess authorizeMaterial(SecurityPrincipal principal, String organizerRef, String materialRef) {
        authorizeRead(principal, organizerRef);
        Organizer organizer = requireOrganizer(organizerRef);
        OrganizerCertificationMaterial material = materialMapper.selectByRefAndOrganizer(materialRef, organizerRef);
        if (material == null || material.getObjectRef() == null) {
            throw ApiExceptions.notFound();
        }
        try {
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                    organizer.getId(), null, "ORGANIZER_CERTIFICATION_MATERIAL_ACCESS_AUTHORIZED", "CERTIFICATION_MATERIAL",
                    materialRef, "SUCCESS", "ACCESS_AUDIT_RECORDED", null, null, null, null,
                    "CERTIFICATION_MATERIAL_OBJECT", material.getObjectRef(), LocalDateTime.now(ZoneOffset.UTC)));
        } catch (RuntimeException exception) {
            throw ApiExceptions.materialAccessAuditUnavailable();
        }
        return new MaterialAccess(material.getObjectRef(), material.getObjectMime(), value(material.getObjectSizeBytes()));
    }

    private ResolvedMaterialObject storeOrResolve(CertificationMaterialRequest request,
                                                            List<MaterialUpload> uploads,
                                                            List<String> objectsToDelete,
                                                            SecurityPrincipal principal,
                                                            String organizerRef,
                                                            LocalDateTime now) {
        MaterialUpload upload = findUpload(request, uploads);
        if (upload != null) {
            validateUpload(upload);
            String objectRef = externalRefGenerator.generate("obj");
            PrivateObjectStore.StoredObject stored = objectStore().put(objectRef, upload.content(), upload.mime());
            objectsToDelete.add(objectRef);
            FileMetadataEntity file = new FileMetadataEntity();
            file.setOwnerAccountId(principal.accountId());
            file.setObjectRef(stored.objectRef());
            file.setObjectKey(stored.objectRef());
            file.setObjectMime(stored.mime());
            file.setObjectSizeBytes(stored.sizeBytes());
            file.setObjectSha256(stored.sha256().toLowerCase(java.util.Locale.ROOT));
            file.setLifecycleStatusCode("BOUND");
            file.setCreatedAt(now);
            file.setUpdatedAt(now);
            file.setVersion(0L);
            if (fileMetadataMapper.insert(file) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
            return new ResolvedMaterialObject(file.getId(), stored);
        }
        if (request.getObjectRef() == null || request.getObjectRef().isBlank()) {
            if (request.getStructuredFacts() == null || request.getStructuredFacts().isEmpty()) {
                throw ApiExceptions.validation("材料必须包含对象引用或结构化事实。");
            }
            return null;
        }
        String objectRef = request.getObjectRef();
        if (!objectRef.matches("obj_[0-9a-f]{32}")) {
            throw ApiExceptions.validation("材料对象引用格式无效。");
        }
        if (materialMapper.countByOrganizerAndObjectRef(organizerRef, objectRef) > 0) {
            FileMetadataEntity file = fileMetadataMapper.selectByObjectRef(objectRef);
            if (file == null) {
                throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
            }
            return new ResolvedMaterialObject(file.getId(), headAndValidate(objectRef));
        }
        FileMetadataEntity ownedFile = fileMetadataMapper.selectOwnedAccessible(objectRef, principal.accountId());
        if (ownedFile == null) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        PrivateObjectStore.StoredObject stored = headAndValidate(objectRef);
        if (!Objects.equals(ownedFile.getObjectMime(), stored.mime())
                || !Objects.equals(ownedFile.getObjectSizeBytes(), stored.sizeBytes())
                || ownedFile.getObjectSha256() == null
                || !ownedFile.getObjectSha256().equalsIgnoreCase(stored.sha256())) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        long currentFileVersion = value(ownedFile.getVersion());
        if (fileMetadataMapper.markBound(ownedFile.getId(), currentFileVersion, now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        return new ResolvedMaterialObject(ownedFile.getId(), stored);
    }

    private record ResolvedMaterialObject(Long fileMetadataId, PrivateObjectStore.StoredObject object) {}

    private PrivateObjectStore.StoredObject headAndValidate(String objectRef) {
        try {
            PrivateObjectStore.StoredObject stored = objectStore().head(objectRef);
            validateStored(stored);
            return stored;
        } catch (ObjectStoreException exception) {
            throw ApiExceptions.materialObjectUnavailable();
        }
    }

    private MaterialUpload findUpload(CertificationMaterialRequest request, List<MaterialUpload> uploads) {
        return uploads == null ? null : uploads.stream()
                .filter(item -> Objects.equals(item.materialCode(), request.getMaterialCode()))
                .findFirst().orElse(null);
    }

    private OrganizerCertificationMaterial toMaterial(CertificationMaterialRequest request,
                                                       OrganizerCertificationCase certificationCase,
                                                       SecurityPrincipal principal,
                                                       LocalDateTime now,
                                                       ResolvedMaterialObject resolved) {
        PrivateObjectStore.StoredObject stored = resolved == null ? null : resolved.object();
        OrganizerCertificationMaterial material = new OrganizerCertificationMaterial();
        material.setMaterialRef(externalRefGenerator.generate("mat"));
        material.setCaseRef(certificationCase.getCaseRef());
        material.setMaterialCode(request.getMaterialCode());
        Long maxVersion = materialMapper.selectMaxVersion(certificationCase.getCaseRef(), request.getMaterialCode());
        long requestedVersion = value(request.getMaterialVersion());
        long version = requestedVersion > 0 ? requestedVersion : value(maxVersion) + 1;
        if (version <= value(maxVersion)) {
            throw ApiExceptions.conflict("MATERIAL_VERSION_CONFLICT");
        }
        material.setMaterialVersion(version);
        if (stored != null) {
            material.setFileMetadataId(resolved.fileMetadataId());
            material.setObjectRef(stored.objectRef());
            material.setObjectSha256(stored.sha256());
            material.setObjectMime(stored.mime());
            material.setObjectSizeBytes(stored.sizeBytes());
        }
        material.setStructuredFacts(toJson(request.getStructuredFacts()));
        material.setSubmissionStatus("SUBMITTED");
        material.setVisibilityClass("ORGANIZER_OWN");
        material.setSubmittedByAccountRef(principal.accountRef());
        material.setSubmittedAt(now);
        return material;
    }

    private void validateDecisionRequest(OrganizerCertificationDecisionRequest request) {
        if (request == null || request.getCaseRef() == null
                || !request.getCaseRef().matches("case_[0-9a-f]{32}")
                || request.getExpectedVersion() == null || request.getExpectedVersion() < 0
                || request.getDecisionCode() == null
                || !Set.of("CORRECTION_REQUIRED", "APPROVED", "REJECTED")
                .contains(request.getDecisionCode())
                || request.getReason() == null || request.getReason().isBlank()
                || request.getReason().length() > 2000) {
            throw ApiExceptions.validation("认证审核结论请求无效。");
        }
        if (!"APPROVED".equals(request.getDecisionCode())
                && (request.getValidFrom() != null || request.getValidUntil() != null)) {
            throw ApiExceptions.validation("validFrom、validUntil 仅允许随 APPROVED 提交。");
        }
    }

    private void validateSubmissionState(OrganizerCertificationCurrent current, String caseKind, String sourceCaseRef) {
        if ("FIRST".equals(caseKind) && !"NOT_SUBMITTED".equals(current.getCurrentEffectStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_FIRST_SUBMISSION_NOT_ALLOWED");
        }
        if ("NORMAL_UPDATE".equals(caseKind) && !"APPROVED_VALID".equals(current.getCurrentEffectStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_NORMAL_UPDATE_NOT_ALLOWED");
        }
        if ("REAUTHENTICATION".equals(caseKind) && "APPROVED_VALID".equals(current.getCurrentEffectStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_REAUTHENTICATION_NOT_ALLOWED");
        }
        if ("CORRECTION".equals(caseKind)
                && (!Objects.equals(sourceCaseRef, current.getCurrentCaseRef())
                || !"CORRECTION_REQUIRED".equals(current.getProcessStatus()))) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CORRECTION_NOT_ALLOWED");
        }
        if ("IN_REVIEW".equals(current.getProcessStatus())) {
            throw ApiExceptions.conflict("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
        }
    }

    private void validateCorrectionSourceCase(String organizerRef, String caseKind, String sourceCaseRef) {
        if (!"CORRECTION".equals(caseKind)) {
            return;
        }
        OrganizerCertificationCase sourceCase = caseMapper.selectByRefAndOrganizerForUpdate(
                sourceCaseRef, organizerRef);
        if (sourceCase == null || !sourceCase.isCurrentProcess()
                || !"CORRECTION_REQUIRED".equals(sourceCase.getCaseStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CORRECTION_NOT_ALLOWED");
        }
    }

    private void validateMaterials(List<CertificationMaterialRequest> materials, String caseKind) {
        if (materials == null || materials.isEmpty() || materials.size() > 3) {
            throw ApiExceptions.validation("认证材料数量无效。");
        }
        Set<String> codes = new HashSet<>();
        for (CertificationMaterialRequest material : materials) {
            if (material == null || material.getMaterialCode() == null
                    || !MATERIAL_CODES.contains(material.getMaterialCode())
                   || !codes.add(material.getMaterialCode())) {
                throw ApiExceptions.validation("认证材料代码无效或重复。");
            }
            StructuredFactsRegistry.validate(material.getMaterialCode(), material.getStructuredFacts());
        }
        if (!"CORRECTION".equals(caseKind)
                && (!codes.contains("MAT-ORG-001") || !codes.contains("MAT-ORG-002"))) {
            throw ApiExceptions.validation("首次、正常更新和重新认证必须提交 MAT-ORG-001、MAT-ORG-002；MAT-ORG-003 按适用规则提交。");
        }
    }

    private void validateUpload(MaterialUpload upload) {
        if (upload.content() == null || upload.content().length == 0 || upload.content().length > 10 * 1024 * 1024
                || upload.mime() == null || !MIME_TYPES.contains(upload.mime())) {
            throw ApiExceptions.validation("材料对象格式、大小或媒体类型无效。");
        }
        byte[] content = upload.content();
        boolean magic = ("application/pdf".equals(upload.mime()) && startsWith(content, "%PDF-".getBytes(StandardCharsets.US_ASCII)))
                || ("image/jpeg".equals(upload.mime()) && content.length >= 3
                && (content[0] & 0xff) == 0xff && (content[1] & 0xff) == 0xd8 && (content[2] & 0xff) == 0xff)
                || ("image/png".equals(upload.mime()) && startsWith(content,
                new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a}));
        if (!magic) {
            throw ApiExceptions.validation("材料对象内容与媒体类型不匹配。");
        }
    }

    private void validateStored(PrivateObjectStore.StoredObject stored) {
        if (stored == null || stored.sizeBytes() < 1 || stored.sizeBytes() > 10 * 1024 * 1024
                || stored.mime() == null || !MIME_TYPES.contains(stored.mime())
                || stored.sha256() == null || !stored.sha256().matches("[0-9a-fA-F]{64}")) {
            throw ApiExceptions.materialObjectUnavailable();
        }
    }

    private boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (value[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private OrganizerCertificationCurrent newCurrent(String organizerRef) {
        OrganizerCertificationCurrent current = new OrganizerCertificationCurrent();
        current.setOrganizerRef(organizerRef);
        current.setCurrentEffectStatus("NOT_SUBMITTED");
        current.setVersion(0L);
        current.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        return current;
    }

    private void closeCurrentCaseIfPresent(String organizerRef, String caseRef) {
        if (caseRef == null) {
            return;
        }
        OrganizerCertificationCase previous = caseMapper.selectByRefAndOrganizerForUpdate(caseRef, organizerRef);
        if (previous != null && previous.isCurrentProcess()) {
            long expected = value(previous.getVersion());
            previous.setCurrentProcess(false);
            previous.setCaseStatus("CLOSED");
            previous.setVersion(expected + 1);
            if (caseMapper.update(previous, expected) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
        }
    }

    private String rejectedEffect(OrganizerCertificationCurrent current,
                                  OrganizerCertificationCase certificationCase) {
        if ("NORMAL_UPDATE".equals(certificationCase.getCaseKind())
                && "APPROVED_VALID".equals(current.getCurrentEffectStatus())) {
            return "APPROVED_VALID";
        }
        return "REJECTED";
    }

    private void appendHistory(String organizerRef, String caseRef, String fromEffect, String toEffect,
                               String reasonCode, String reasonText, String actorAccountRef,
                               LocalDateTime occurredAt, long version, String auditRef) {
        OrganizerCertificationHistory history = new OrganizerCertificationHistory();
        history.setHistoryRef(externalRefGenerator.generate("hist"));
        history.setOrganizerRef(organizerRef);
        history.setCaseRef(caseRef);
        history.setFromEffectStatus(fromEffect);
        history.setToEffectStatus(toEffect == null ? "NOT_SUBMITTED" : toEffect);
        history.setReasonCode(reasonCode == null ? "UNSPECIFIED" : reasonCode);
        history.setReasonText(reasonText);
        history.setActorAccountRef(actorAccountRef);
        history.setOccurredAt(occurredAt);
        history.setVersion(version);
        history.setAuditRef(auditRef);
        if (historyMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private String recordAudit(IdempotencyGuard.Decision idempotency, AuditEvent event) {
        requiredAuditService.record(event);
        AuditLog audit = auditLogMapper.selectRecentIdempotency(idempotency.scope(), idempotency.keyHash(),
                LocalDateTime.now(ZoneOffset.UTC).minusDays(7));
        if (audit == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return audit.getAuditRef();
    }

    private OrganizerCertificationViews.Certification toView(String organizerRef) {
        OrganizerCertificationCurrent current = currentMapper.selectByOrganizerRef(organizerRef);
        if (current == null) {
            return new OrganizerCertificationViews.Certification(organizerRef, "NOT_SUBMITTED", null, null,
                    null, null, null, null, List.of(), 0L, false);
        }
        List<OrganizerCertificationMaterial> materials = current.getCurrentCaseRef() == null
                ? List.of() : materialMapper.listByCase(current.getCurrentCaseRef());
        List<OrganizerCertificationViews.MaterialMetadata> metadata = materials.stream().map(material ->
                new OrganizerCertificationViews.MaterialMetadata(material.getMaterialRef(), material.getCaseRef(),
                        material.getMaterialCode(), material.getObjectRef(), material.getObjectSha256(),
                        material.getObjectMime(), value(material.getObjectSizeBytes()))).toList();
        return new OrganizerCertificationViews.Certification(organizerRef, current.getCurrentEffectStatus(),
                current.getCurrentCertificationRef(), current.getCurrentCaseRef(), current.getCurrentValidFrom(),
                current.getCurrentValidUntil(), current.getProcessKind(), current.getProcessStatus(), metadata,
                value(current.getVersion()), false);
    }

    private void authorizeRead(SecurityPrincipal principal, String organizerRef) {
        ScopeGuard.RoleContext context = scopeGuard.resolveApprovedRole(principal.accountId());
        if (RoleCodes.ORGANIZER_ADMIN.equals(context.roleCode())) {
            scopeGuard.requireOrganizerAdmin(principal, organizerRef);
            return;
        }
        if (RoleCodes.PLATFORM_ADMIN.equals(context.roleCode())
                || RoleCodes.PLATFORM_CERT_REVIEWER.equals(context.roleCode())) {
            requireOrganizer(organizerRef);
            return;
        }
        throw ApiExceptions.forbidden();
    }

    private void requirePlatformGovernance(SecurityPrincipal principal) {
        ScopeGuard.RoleContext context = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!RoleCodes.PLATFORM_ADMIN.equals(context.roleCode())
                && !RoleCodes.PLATFORM_CERT_REVIEWER.equals(context.roleCode())) {
            throw ApiExceptions.forbidden();
        }
    }

    private void requirePlatformAdmin(SecurityPrincipal principal) {
        ScopeGuard.RoleContext context = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!RoleCodes.PLATFORM_ADMIN.equals(context.roleCode())) {
            throw ApiExceptions.forbidden();
        }
    }

    private Organizer requireOrganizer(String organizerRef) {
        Organizer organizer = organizerMapper.selectByRef(organizerRef);
        if (organizer == null) {
            throw ApiExceptions.notFound();
        }
        return organizer;
    }

    private PrivateObjectStore objectStore() {
        PrivateObjectStore store = objectStoreProvider.getIfAvailable();
        if (store == null) {
            throw ApiExceptions.materialObjectUnavailable();
        }
        return store;
    }

    private void deleteUploadedObjects(List<String> refs) {
        for (String ref : refs) {
            try {
                objectStore().delete(ref);
            } catch (RuntimeException ignored) {
                // 数据库事务仍然回滚；清理失败由对象存储生命周期策略兜底。
            }
        }
    }

    private void scheduleNotification(Long recipientAccountId, Long createdByAccountId, Long organizerId,
                                      String sourceEventKey, String title, String summary) {
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(
                sourceEventKey,
                List.of(new NoticeService.NotificationCommand(recipientAccountId, organizerId, null,
                        sourceEventKey, "CERTIFICATION_STATUS_CHANGED", title, summary, createdByAccountId)),
                organizerId, null));
    }

    private String roleCode(SecurityPrincipal principal) {
        return scopeGuard.resolveApprovedRole(principal.accountId()).roleCode();
    }

    private Object fingerprint(String kind, Object request, List<MaterialUpload> uploads) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("kind", kind);
        value.put("request", request);
        List<Map<String, Object>> uploadValues = new ArrayList<>();
        if (uploads != null) {
            for (MaterialUpload upload : uploads) {
                Map<String, Object> uploadValue = new LinkedHashMap<>();
                uploadValue.put("materialCode", upload.materialCode());
                uploadValue.put("materialVersion", value(upload.materialVersion()));
                uploadValue.put("mime", upload.mime());
                uploadValue.put("sha256", Sha256.hex(upload.content() == null ? new byte[0] : upload.content()));
                uploadValues.add(uploadValue);
            }
        }
        uploadValues.sort(Comparator.comparing((Map<String, Object> item) ->
                        String.valueOf(item.get("materialCode")))
                .thenComparing(item -> String.valueOf(item.get("materialVersion")))
                .thenComparing(item -> String.valueOf(item.get("sha256"))));
        value.put("uploads", uploadValues);
        return value;
    }

    private String toJson(Map<String, String> value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw ApiExceptions.validation("结构化事实无效。");
        }
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }
}
