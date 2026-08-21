package com.zcx.controller.file;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.file.FileUploadIntentRequestDTO;
import com.zcx.domain.vo.file.FileUploadViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.file.CertificationFileService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** API-SUP-001 商户认证文件上传意图和完成确认接口。 */
@RestController
@Validated
@RequestMapping("/api/v1/files")
public class FileUploadController {

    private static final String FILE_REF = "^obj_[0-9a-f]{32}$";

    @Resource
    private ObjectProvider<CertificationFileService> serviceProvider;

    @PostMapping("/upload-intents")
    public ResponseEntity<Result<FileUploadViews.UploadIntentVO>> createIntent(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody FileUploadIntentRequestDTO request) {
        ServiceResult<FileUploadViews.UploadIntentVO> result = service().createUploadIntent(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @PostMapping("/{fileRef}/complete")
    public ResponseEntity<Result<FileUploadViews.UploadCompletionVO>> complete(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = FILE_REF) String fileRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestPart("file") MultipartFile file) {
        ServiceResult<FileUploadViews.UploadCompletionVO> result = service().completeUpload(
                SecurityPrincipalSupport.require(principal), fileRef, idempotencyKey, file);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private CertificationFileService service() {
        CertificationFileService service = serviceProvider.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
