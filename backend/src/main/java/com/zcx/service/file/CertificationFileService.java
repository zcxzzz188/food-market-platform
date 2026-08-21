package com.zcx.service.file;

import com.zcx.domain.dto.file.FileUploadIntentRequestDTO;
import com.zcx.domain.vo.file.FileUploadViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** cross-cutting 文件元数据与商户认证材料类型化关联边界。 */
public interface CertificationFileService {
    ServiceResult<FileUploadViews.UploadIntentVO> createUploadIntent(
            SecurityPrincipal principal, FileUploadIntentRequestDTO request, String idempotencyKey);

    ServiceResult<FileUploadViews.UploadCompletionVO> completeUpload(
            SecurityPrincipal principal, String fileRef, String idempotencyKey, MultipartFile file);

    void bindExistingFiles(Long merchantMaterialId, Long ownerAccountId, List<String> objectRefs);
}
