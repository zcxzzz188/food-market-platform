package com.zcx.domain.vo.file;

import lombok.Data;

public final class FileUploadViews {

    private FileUploadViews() {
    }

    @Data
    public static class UploadIntentVO {
        private String fileRef;
        private String uploadMethod;
        private String businessPurposeCode;
        private String expectedMime;
        private Long expectedSizeBytes;
        private String expectedSha256;
        private String lifecycleStatusCode;
    }

    @Data
    public static class UploadCompletionVO {
        private String fileRef;
        private String objectMime;
        private Long objectSizeBytes;
        private String objectSha256;
        private String lifecycleStatusCode;
    }
}
