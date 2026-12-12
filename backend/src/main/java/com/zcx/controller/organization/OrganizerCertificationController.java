package com.zcx.controller.organization;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.organization.CertificationMaterialRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationDecisionRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationHistoryQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationInvalidationRequest;
import com.zcx.domain.dto.organization.OrganizerCertificationQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationSubmissionRequest;
import com.zcx.domain.dto.organization.StructuredFactsJsonDeserializer;
import com.zcx.domain.vo.organization.OrganizerCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.objectstorage.ObjectStoreException;
import com.zcx.service.objectstorage.PrivateObjectStore;
import com.zcx.service.organization.OrganizerCertificationService;
import jakarta.annotation.Resource;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import jakarta.validation.Valid;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 组织认证治理、案件提交、人工结论和受审计材料原件访问接口。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class OrganizerCertificationController {

    private static final java.util.regex.Pattern INDEXED_MATERIAL_PART = java.util.regex.Pattern.compile(
            "^materials\\[(\\d+)\\](?:\\.|\\[)(materialCode|materialVersion|file|structuredFactsJson)\\]?$"
    );

    @Resource
    private ObjectProvider<OrganizerCertificationService> serviceProvider;

    @Resource
    private ObjectProvider<PrivateObjectStore> objectStoreProvider;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private Validator validator;

    @GetMapping("/organizers")
    public Result<OrganizerCertificationViews.GovernanceListVO> list(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid OrganizerCertificationQueryDTO query) {
        return Result.success(service().listGovernance(SecurityPrincipalSupport.require(principal), query));
    }

    @GetMapping("/organizers/{organizerRef}/certification")
    public Result<OrganizerCertificationViews.Certification> get(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef) {
        return Result.success(service().get(SecurityPrincipalSupport.require(principal), organizerRef));
    }

    @PostMapping(value = "/organizers/{organizerRef}/certification",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> submitFirst(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest request) {
        return submit(principal, organizerRef, "FIRST", idempotencyKey, request, 201);
    }

    @GetMapping("/organizers/{organizerRef}/certification/history")
    public Result<OrganizerCertificationViews.HistoryListVO> history(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @Valid OrganizerCertificationHistoryQueryDTO query) {
        return Result.success(service().history(SecurityPrincipalSupport.require(principal), organizerRef, query));
    }

    @PostMapping(value = "/organizers/{organizerRef}/certification/corrections",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> submitCorrection(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest request) {
        return submit(principal, organizerRef, "CORRECTION", idempotencyKey, request, 200);
    }

    @PostMapping(value = "/organizers/{organizerRef}/certification/updates",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> submitUpdate(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest request) {
        return submit(principal, organizerRef, "NORMAL_UPDATE", idempotencyKey, request, 202);
    }

    @PostMapping(value = "/organizers/{organizerRef}/certification/reauthentication",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> submitReauthentication(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest request) {
        return submit(principal, organizerRef, "REAUTHENTICATION", idempotencyKey, request, 202);
    }

    @PostMapping("/organizers/{organizerRef}/certification/decision")
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> decide(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody OrganizerCertificationDecisionRequest request) {
        ServiceResult<OrganizerCertificationViews.Certification> result = service().decide(
                SecurityPrincipalSupport.require(principal), organizerRef, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @PostMapping("/organizers/{organizerRef}/certification/invalidation")
    public ResponseEntity<Result<OrganizerCertificationViews.Certification>> invalidate(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody OrganizerCertificationInvalidationRequest request) {
        ServiceResult<OrganizerCertificationViews.Certification> result = service().invalidate(
                SecurityPrincipalSupport.require(principal), organizerRef, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @GetMapping("/organizers/{organizerRef}/certification/materials/{materialRef}")
    public ResponseEntity<InputStreamResource> material(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @PathVariable @Pattern(regexp = "^mat_[0-9a-f]{32}$") String materialRef) {
        OrganizerCertificationService.MaterialAccess access = service().authorizeMaterial(
                SecurityPrincipalSupport.require(principal), organizerRef, materialRef);
        PrivateObjectStore store = objectStoreProvider.getIfAvailable();
        if (store == null) {
            throw ApiExceptions.materialObjectUnavailable();
        }
        try {
            PrivateObjectStore.StoredObject object = store.read(access.objectRef());
            if (object == null || object.content() == null) {
                throw ApiExceptions.materialObjectUnavailable();
            }
            MediaType mediaType = MediaType.parseMediaType(access.mime());
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .contentLength(access.sizeBytes())
                    .header("Cache-Control", "no-store")
                    .header("Content-Disposition", "attachment; filename=\"" + materialRef + "\"")
                    .body(new InputStreamResource(object.content()));
        } catch (ObjectStoreException | IllegalArgumentException exception) {
            throw ApiExceptions.materialObjectUnavailable();
        }
    }

    private ResponseEntity<Result<OrganizerCertificationViews.Certification>> submit(
            SecurityPrincipal principal,
            String organizerRef,
            String caseKind,
            String idempotencyKey,
            HttpServletRequest httpRequest,
            int status) {
        SecurityPrincipal requiredPrincipal = SecurityPrincipalSupport.require(principal);
        ParsedSubmission parsed = parseSubmission(httpRequest);
        validate(parsed.request());
        ServiceResult<OrganizerCertificationViews.Certification> result = service().submit(
                requiredPrincipal, organizerRef, caseKind, parsed.request(), parsed.uploads(), idempotencyKey);
        return ResponseEntity.status(status)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private ParsedSubmission parseSubmission(HttpServletRequest request) {
        String contentType = request.getContentType();
        try {
            if (contentType != null && contentType.toLowerCase().startsWith(MediaType.MULTIPART_FORM_DATA_VALUE)) {
                return parseMultipart(request);
            }
            return new ParsedSubmission(objectMapper.readValue(request.getInputStream(),
                    OrganizerCertificationSubmissionRequest.class), List.of());
        } catch (IOException | ServletException exception) {
            throw ApiExceptions.validation("认证提交请求格式无效。");
        }
    }

    private ParsedSubmission parseMultipart(HttpServletRequest request) throws IOException, ServletException {
        List<Part> parts = new ArrayList<>(request.getParts());
        Map<Integer, IndexedMaterialParts> indexedMaterials = new TreeMap<>();
        List<String> codes = new ArrayList<>();
        String correctionNote = null;
        String sourceCaseRef = null;
        List<Part> files = new ArrayList<>();
        for (Part part : parts) {
            Matcher indexed = INDEXED_MATERIAL_PART.matcher(part.getName());
            if (indexed.matches()) {
                IndexedMaterialParts material = indexedMaterials.computeIfAbsent(
                        Integer.valueOf(indexed.group(1)), ignored -> new IndexedMaterialParts());
                switch (indexed.group(2)) {
                    case "materialCode" -> material.materialCode = readPart(part);
                    case "materialVersion" -> material.materialVersion = readPart(part);
                    case "structuredFactsJson" -> material.structuredFactsJson = readPart(part);
                    case "file" -> material.file = part;
                    default -> throw ApiExceptions.validation("认证材料 multipart 字段无效。");
                }
            } else if ("materialCodes".equals(part.getName())) {
                String value = readPart(part);
                for (String code : value.split(",")) {
                    if (!code.isBlank()) {
                        codes.add(code.trim());
                    }
                }
            } else if ("correctionNote".equals(part.getName())) {
                correctionNote = readPart(part);
            } else if ("sourceCaseRef".equals(part.getName())) {
                sourceCaseRef = readPart(part);
            } else if ("files".equals(part.getName())) {
                files.add(part);
            }
        }
        OrganizerCertificationSubmissionRequest submission = new OrganizerCertificationSubmissionRequest();
        String expectedVersion = request.getParameter("expectedVersion");
        if (expectedVersion == null) {
            for (Part part : parts) {
                if ("expectedVersion".equals(part.getName())) {
                    expectedVersion = readPart(part);
                    break;
                }
            }
        }
        try {
        submission.setExpectedVersion(Long.valueOf(expectedVersion));
        } catch (RuntimeException exception) {
            throw ApiExceptions.validation("expectedVersion 无效。");
        }
        submission.setCorrectionNote(correctionNote);
        submission.setSourceCaseRef(sourceCaseRef);
        List<CertificationMaterialRequest> materials = new ArrayList<>();
        List<OrganizerCertificationService.MaterialUpload> uploads = new ArrayList<>();
        if (!indexedMaterials.isEmpty()) {
            if (!codes.isEmpty() || !files.isEmpty()) {
                throw ApiExceptions.validation("认证材料 multipart 编码不能混用。");
            }
            for (IndexedMaterialParts indexed : indexedMaterials.values()) {
                if (indexed.materialCode == null || indexed.file == null) {
                    throw ApiExceptions.validation("认证材料必须同时包含 materialCode 和 file。");
                }
                CertificationMaterialRequest material = new CertificationMaterialRequest();
                material.setMaterialCode(indexed.materialCode);
                material.setMaterialVersion(parseOptionalVersion(indexed.materialVersion));
                material.setStructuredFacts(parseStructuredFacts(indexed.structuredFactsJson));
                materials.add(material);
                uploads.add(new OrganizerCertificationService.MaterialUpload(indexed.materialCode,
                        material.getMaterialVersion(), readLimited(indexed.file.getInputStream()),
                        indexed.file.getContentType()));
            }
        } else {
            if (codes.size() != files.size()) {
                throw ApiExceptions.validation("认证材料代码与文件数量不一致。");
            }
            for (int i = 0; i < files.size(); i++) {
                Part file = files.get(i);
                CertificationMaterialRequest material = new CertificationMaterialRequest();
                material.setMaterialCode(codes.get(i));
                materials.add(material);
                uploads.add(new OrganizerCertificationService.MaterialUpload(codes.get(i), null,
                        readLimited(file.getInputStream()), file.getContentType()));
            }
        }
        submission.setMaterials(materials);
        return new ParsedSubmission(submission, uploads);
    }

    private Long parseOptionalVersion(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            throw ApiExceptions.validation("materialVersion 无效。");
        }
    }

    private Map<String, String> parseStructuredFacts(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return StructuredFactsJsonDeserializer.parse(objectMapper, value);
        } catch (IOException | RuntimeException exception) {
            throw ApiExceptions.validation("structuredFactsJson 无效。");
        }
    }

    private String readPart(Part part) throws IOException {
        return new String(part.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    }

    private byte[] readLimited(InputStream input) throws IOException {
        try (InputStream stream = input) {
            byte[] value = stream.readNBytes(10 * 1024 * 1024 + 1);
            if (value.length > 10 * 1024 * 1024) {
                throw ApiExceptions.validation("材料对象超过 10MiB 限制。");
            }
            return value;
        }
    }

    private <T> void validate(T value) {
        if (value == null) {
            throw ApiExceptions.validation("请求体不能为空。");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(value);
        if (!violations.isEmpty()) {
            throw ApiExceptions.validation(violations.iterator().next().getMessage());
        }
    }

    private OrganizerCertificationService service() {
        OrganizerCertificationService service = serviceProvider.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }

    private record ParsedSubmission(OrganizerCertificationSubmissionRequest request,
                                    List<OrganizerCertificationService.MaterialUpload> uploads) {
    }

    private static final class IndexedMaterialParts {
        private String materialCode;
        private String materialVersion;
        private String structuredFactsJson;
        private Part file;
    }
}
