package com.zcx.service.file.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.file.FileUploadIntentRequestDTO;
import com.zcx.domain.entity.file.CertificationMaterialFileLinkEntity;
import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.vo.file.FileUploadViews;
import com.zcx.mapper.file.CertificationMaterialFileLinkMapper;
import com.zcx.mapper.file.FileMetadataMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.file.CertificationFileService;
import com.zcx.service.objectstorage.ObjectStoreException;
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Lazy
public class CertificationFileServiceImpl implements CertificationFileService {

    private static final Pattern OBJECT_REF_PATTERN = Pattern.compile("^obj_[0-9a-f]{32}$");
    private static final Set<String> MIME_TYPES = Set.of("application/pdf", "image/jpeg", "image/png");
    private static final int MAX_FILE_SIZE = 10 * 1024 * 1024;

    private final FileMetadataMapper fileMetadataMapper;
    private final CertificationMaterialFileLinkMapper linkMapper;
    private final MerchantCertificationQueryMapper merchantQueryMapper;
    private final ExternalRefGenerator externalRefGenerator;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final ObjectProvider<PrivateObjectStore> objectStoreProvider;
    private final com.zcx.service.ScopeGuard scopeGuard;

    public CertificationFileServiceImpl(FileMetadataMapper fileMetadataMapper,
                                        CertificationMaterialFileLinkMapper linkMapper,
                                        MerchantCertificationQueryMapper merchantQueryMapper,
                                        ExternalRefGenerator externalRefGenerator,
                                        IdempotencyGuard idempotencyGuard,
                                        RequiredAuditService requiredAuditService,
                                        ObjectProvider<PrivateObjectStore> objectStoreProvider,
                                        com.zcx.service.ScopeGuard scopeGuard) {
        this.fileMetadataMapper = fileMetadataMapper;
        this.linkMapper = linkMapper;
        this.merchantQueryMapper = merchantQueryMapper;
        this.externalRefGenerator = externalRefGenerator;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.objectStoreProvider = objectStoreProvider;
        this.scopeGuard = scopeGuard;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<FileUploadViews.UploadIntentVO> createUploadIntent(
            SecurityPrincipal principal, FileUploadIntentRequestDTO request, String idempotencyKey) {
        if (principal == null || request == null) {
            throw ApiExceptions.validation("文件上传意图请求无效。");
        }
        var role = scopeGuard.resolveApprovedRole(principal.accountId());
        String purpose = request.getBusinessPurposeCode();
        if (!Set.of("MERCHANT_CERTIFICATION_MATERIAL", "ACTIVITY_ADMISSION_MATERIAL", "ONSITE_EVIDENCE").contains(purpose)) {
            throw ApiExceptions.businessPrecondition("FILE_PURPOSE_DENIED");
        }
        if ("ONSITE_EVIDENCE".equals(purpose)) {
            if ("FOOD_MERCHANT".equals(role.roleCode())) {
                requireRegisteredMerchant(principal.accountId());
            } else if (!Set.of("ORGANIZER_ADMIN", "ORGANIZER_STAFF").contains(role.roleCode())
                    || role.currentMembers().isEmpty()) {
                throw ApiExceptions.forbidden();
            }
        } else if ("MERCHANT_CERTIFICATION_MATERIAL".equals(purpose)) {
            if (!"FOOD_MERCHANT".equals(role.roleCode())) {
                throw ApiExceptions.forbidden();
            }
            var merchant = merchantQueryMapper.selectMerchantByAccountForUpdate(principal.accountId());
            if (merchant != null && !Set.of("IN_PROGRESS", "CORRECTION_REQUIRED", "REGISTRATION_COMPLETED")
                    .contains(merchant.getRegistrationStatusCode())) {
                throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
            }
        } else {
            requireRegisteredMerchant(principal.accountId());
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "file:upload-intent:" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            FileMetadataEntity previous = selectOwned(decision.previous().getResultResourceRef(), principal.accountId());
            return new ServiceResult<>(toIntent(previous, request.getBusinessPurposeCode()), true);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        FileMetadataEntity metadata = new FileMetadataEntity();
        metadata.setOwnerAccountId(principal.accountId());
        metadata.setObjectRef(externalRefGenerator.generate("obj"));
        metadata.setObjectKey(metadata.getObjectRef());
        metadata.setObjectMime(request.getObjectMime());
        metadata.setObjectSizeBytes(request.getObjectSizeBytes());
        metadata.setObjectSha256(request.getObjectSha256());
        metadata.setLifecycleStatusCode("UNBOUND");
        metadata.setCreatedAt(now);
        metadata.setUpdatedAt(now);
        metadata.setVersion(0L);
        try {
            if (fileMetadataMapper.insert(metadata) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        } catch (DuplicateKeyException exception) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        recordAudit("FILE_UPLOAD_INTENT_CREATED", metadata.getObjectRef(), principal.accountId(), decision);
        return new ServiceResult<>(toIntent(metadata, request.getBusinessPurposeCode()), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<FileUploadViews.UploadCompletionVO> completeUpload(
            SecurityPrincipal principal, String fileRef, String idempotencyKey,
            MultipartFile file) {
        if (principal == null || fileRef == null || !OBJECT_REF_PATTERN.matcher(fileRef).matches()) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "file:complete:" + principal.accountId() + ":" + fileRef, idempotencyKey, fileRef);
        FileMetadataEntity metadata = selectOwned(fileRef, principal.accountId());
        if (decision.replayed()) {
            return new ServiceResult<>(toCompletion(metadata), true);
        }
        if (!"UNBOUND".equals(metadata.getLifecycleStatusCode())) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        if (file == null || file.isEmpty() || file.getSize() > MAX_FILE_SIZE) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        if (content.length > MAX_FILE_SIZE) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        String actualMime = file.getContentType();
        if (!isValidContent(metadata, actualMime, content)) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        PrivateObjectStore store = objectStoreProvider.getIfAvailable();
        if (store == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        PrivateObjectStore.StoredObject stored;
        try {
            stored = store.put(fileRef, content, actualMime);
        } catch (ObjectStoreException exception) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        if (stored == null || stored.sha256() == null
                || !fileRef.equals(stored.objectRef())
                || !metadata.getObjectMime().equals(stored.mime())
                || !metadata.getObjectSizeBytes().equals(stored.sizeBytes())
                || !metadata.getObjectSha256().equals(stored.sha256())) {
            throw ApiExceptions.businessPrecondition("FILE_VALIDATION_FAILED");
        }
        if (!"ACCESSIBLE".equals(metadata.getLifecycleStatusCode())) {
            metadata.setLifecycleStatusCode("ACCESSIBLE");
            metadata.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            metadata.setVersion(metadata.getVersion() + 1);
            if (fileMetadataMapper.updateById(metadata) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        }
        recordAudit("FILE_UPLOAD_COMPLETED", fileRef, principal.accountId(), decision);
        return new ServiceResult<>(toCompletion(metadata), false);
    }

    @Override
    public void bindExistingFiles(Long merchantMaterialId, Long ownerAccountId, List<String> objectRefs) {
        if (objectRefs == null || objectRefs.isEmpty()) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        if (ownerAccountId == null || !linkMapper.existsOwnedMaterial(merchantMaterialId, ownerAccountId)) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        for (String objectRef : objectRefs) {
            if (objectRef == null || !OBJECT_REF_PATTERN.matcher(objectRef).matches()) {
                throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
            }
            FileMetadataEntity metadata = fileMetadataMapper.selectOne(
                    Wrappers.<FileMetadataEntity>lambdaQuery()
                            .eq(FileMetadataEntity::getObjectRef, objectRef)
                            .last("LIMIT 1"));
            if (metadata == null || !ownerAccountId.equals(metadata.getOwnerAccountId())
                    || !("ACCESSIBLE".equals(metadata.getLifecycleStatusCode())
                            || "BOUND".equals(metadata.getLifecycleStatusCode()))
                    || linkMapper.existsActivityBinding(metadata.getId()) || linkMapper.existsOnsiteBinding(metadata.getId())) {
                throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
            }
            CertificationMaterialFileLinkEntity link = new CertificationMaterialFileLinkEntity();
            link.setMerchantMaterialId(merchantMaterialId);
            link.setFileMetadataId(metadata.getId());
            link.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            link.setVersion(0L);
            try {
                if (linkMapper.insert(link) != 1) {
                    throw ApiExceptions.dependencyUnavailable();
                }
            } catch (DuplicateKeyException exception) {
                throw ApiExceptions.concurrencyConflict();
            }
            metadata.setLifecycleStatusCode("BOUND");
            metadata.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            metadata.setVersion(metadata.getVersion() + 1);
            fileMetadataMapper.updateById(metadata);
        }
    }

    private void requireRegisteredMerchant(Long accountId) {
        var merchant = accountId == null ? null : merchantQueryMapper.selectMerchantByAccountForUpdate(accountId);
        if (merchant == null || !"REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode())) {
            throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
        }
    }

    private FileMetadataEntity selectOwned(String fileRef, Long accountId) {
        FileMetadataEntity metadata = fileRef == null ? null : fileMetadataMapper.selectOne(
                Wrappers.<FileMetadataEntity>lambdaQuery()
                        .eq(FileMetadataEntity::getObjectRef, fileRef)
                        .last("LIMIT 1"));
        if (metadata == null || !accountId.equals(metadata.getOwnerAccountId())) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        return metadata;
    }

    private FileUploadViews.UploadIntentVO toIntent(FileMetadataEntity metadata, String purpose) {
        FileUploadViews.UploadIntentVO view = new FileUploadViews.UploadIntentVO();
        view.setFileRef(metadata.getObjectRef());
        view.setUploadMethod("PRIVATE_OBJECT_STORE");
        view.setBusinessPurposeCode(purpose);
        view.setExpectedMime(metadata.getObjectMime());
        view.setExpectedSizeBytes(metadata.getObjectSizeBytes());
        view.setExpectedSha256(metadata.getObjectSha256());
        view.setLifecycleStatusCode(metadata.getLifecycleStatusCode());
        return view;
    }

    private FileUploadViews.UploadCompletionVO toCompletion(FileMetadataEntity metadata) {
        FileUploadViews.UploadCompletionVO view = new FileUploadViews.UploadCompletionVO();
        view.setFileRef(metadata.getObjectRef());
        view.setObjectMime(metadata.getObjectMime());
        view.setObjectSizeBytes(metadata.getObjectSizeBytes());
        view.setObjectSha256(metadata.getObjectSha256());
        view.setLifecycleStatusCode(metadata.getLifecycleStatusCode());
        return view;
    }

    private boolean isValidContent(FileMetadataEntity metadata, String actualMime, byte[] content) {
        return actualMime != null
                && MIME_TYPES.contains(actualMime)
                && actualMime.equals(metadata.getObjectMime())
                && metadata.getObjectSizeBytes() == content.length
                && metadata.getObjectSha256().equals(Sha256.hex(content))
                && matchesMagic(actualMime, content);
    }

    private boolean matchesMagic(String mime, byte[] content) {
        if ("application/pdf".equals(mime)) {
            return content.length >= 5 && content[0] == '%' && content[1] == 'P'
                    && content[2] == 'D' && content[3] == 'F' && content[4] == '-';
        }
        if ("image/jpeg".equals(mime)) {
            return content.length >= 3 && (content[0] & 0xff) == 0xff
                    && (content[1] & 0xff) == 0xd8 && (content[2] & 0xff) == 0xff;
        }
        return content.length >= 8
                && (content[0] & 0xff) == 0x89 && content[1] == 0x50 && content[2] == 0x4e
                && content[3] == 0x47 && (content[4] & 0xff) == 0x0d && (content[5] & 0xff) == 0x0a
                && (content[6] & 0xff) == 0x1a && (content[7] & 0xff) == 0x0a;
    }

    private void recordAudit(String actionCode, String targetRef, Long accountId,
                             IdempotencyGuard.Decision decision) {
        requiredAuditService.record(new AuditEvent(
                actionCode + ":" + targetRef,
                "HUMAN", accountId, null, null, null, actionCode, "FILE_METADATA", targetRef,
                "SUCCESS", actionCode, null, decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "FILE_METADATA", targetRef, LocalDateTime.now(ZoneOffset.UTC)));
    }
}
