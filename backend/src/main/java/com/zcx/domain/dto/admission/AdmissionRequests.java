package com.zcx.domain.dto.admission;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class AdmissionRequests {
    private AdmissionRequests() { }

    public record Material(@NotBlank @Pattern(regexp="MAT-ACT-00[4-9]|MAT-ACT-010") String materialCode,
                           @NotBlank @Size(max=2000) String summary,
                           @NotNull @Size(max=10) List<@Pattern(regexp="obj_[0-9a-f]{32}") String> fileRefs) { }

    public record PublicationConsent(@NotNull Boolean consentGranted,
                                     Boolean allowMerchantName,
                                     Boolean allowBoothName,
                                     @Size(max=200) String merchantDisplayName,
                                     Boolean scopeAcknowledged) { }

    public record Submission(@NotNull @PositiveOrZero Long expectedVersion,
                             @NotBlank @Size(max=2000) String projectsSummary,
                             @NotNull Boolean conditionsAccepted,
                             @NotNull @PositiveOrZero Long policyVersion,
                             @NotNull @Size(max=7) List<@Valid Material> materials,
                             @Valid PublicationConsent publicationConsent) { }

    public record Command(@NotNull @PositiveOrZero Long expectedVersion,
                          @NotBlank @Size(max=1000) String reasonSummary) { }

    public record Review(@NotNull @PositiveOrZero Long expectedVersion,
                         @NotBlank @Pattern(regexp="MATCH|MISMATCH|UNCLEAR") String locationMatch,
                         @NotBlank @Pattern(regexp="MATCH|MISMATCH|UNCLEAR") String timeMatch,
                         @NotBlank @Pattern(regexp="MATCH|MISMATCH|UNCLEAR") String projectsMatch,
                         @NotBlank @Size(max=1000) String affectedScope,
                         @NotBlank @Size(max=1000) String reasonSummary,
                         @NotNull @Size(max=10) List<@Pattern(regexp="MAT-ACT-00[1-9]|MAT-ACT-010") String> reliedMaterialCodes,
                         @Pattern(regexp="spc_[0-9a-f]{32}") String reusableSpecialRef) { }

    public record Correction(@NotNull @PositiveOrZero Long expectedVersion,
                             @NotBlank @Size(max=1000) String affectedScope,
                             @NotBlank @Size(max=1000) String reasonSummary,
                             @NotNull LocalDateTime dueAt) { }

    public record Special(@NotNull @PositiveOrZero Long expectedVersion,
                          @NotBlank @Pattern(regexp="ALLOW_CONTINUE|DENY_CONTINUE|SUPPLEMENT_REQUIRED") String conclusionCode,
                          @NotBlank @Size(max=1000) String basisSummary,
                          LocalDateTime dueAt) { }

    public record Decision(@NotNull @PositiveOrZero Long expectedVersion,
                           @NotBlank @Pattern(regexp="ALLOW|DENY") String conclusionCode,
                           @NotBlank @Size(max=1000) String reasonSummary) { }

    public record HistoryQuery(@Min(1) Integer pageNum, @Min(1) @Max(100) Integer pageSize) {
        public HistoryQuery {
            pageNum = pageNum == null ? 1 : pageNum;
            pageSize = pageSize == null ? 10 : pageSize;
        }
    }

    public record Query(@Min(1) Integer pageNum, @Min(1) @Max(100) Integer pageSize,
                         @Size(max=48) String statusCode) {
        public Query {
            pageNum = pageNum == null ? 1 : pageNum;
            pageSize = pageSize == null ? 10 : pageSize;
        }
    }
}
