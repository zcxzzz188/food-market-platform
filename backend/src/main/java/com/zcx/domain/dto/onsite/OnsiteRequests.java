package com.zcx.domain.dto.onsite;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;

public final class OnsiteRequests {
    private OnsiteRequests() { }
    public record Query(@Min(1) Integer pageNum, @Min(1) @Max(100) Integer pageSize) {
        public Query { pageNum = pageNum == null ? 1 : pageNum; pageSize = pageSize == null ? 10 : pageSize; }
    }
    public record ParticipationQuery(
            @Min(1) Integer pageNum,
            @Min(1) @Max(100) Integer pageSize,
            @Size(max = 100) String keyword,
            @Pattern(regexp = "ALL|WAITING_CHECKIN|ACTIVE|RECTIFYING|PENDING_RECHECK|ABSENT") String stage) {
        public ParticipationQuery {
            pageNum = pageNum == null ? 1 : pageNum;
            pageSize = pageSize == null ? 10 : pageSize;
        }
    }
    public record LookupQuery(@NotBlank @Size(max = 120) String code) { }
    public record ReminderRequest(@Size(max = 500) String note) { }
    public record DeadlinePolicy(@NotNull @PositiveOrZero Long expectedVersion, @NotNull LocalDateTime deadlineLimitAt,
                                 @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Booth(@NotBlank @Size(max = 64) String code, @NotBlank @Size(max = 200) String label) { }
    public record Allocate(@NotNull @PositiveOrZero Long expectedVersion,
                           @NotBlank @Pattern(regexp = "bth_[0-9a-f]{32}") String boothRef,
                           @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Command(@NotNull @PositiveOrZero Long expectedVersion, @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Attendance(@NotNull @PositiveOrZero Long expectedVersion,
                             @NotBlank @Pattern(regexp = "NORMAL|MANUAL_MISSING|OFFLINE_PENDING|LATE_PENDING|NO_SHOW") String kindCode,
                             @NotNull LocalDateTime occurredAt, @NotBlank @Size(max = 1000) String basisSummary) { }
    public record AttendanceConfirmation(@NotNull @PositiveOrZero Long expectedVersion,
                                         @NotBlank @Pattern(regexp = "CONFIRM|EXCEPTION") String conclusionCode,
                                         @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Inspection(@NotNull @PositiveOrZero Long expectedVersion,
                             @NotBlank @Pattern(regexp = "NORMAL|ABNORMAL") String outcomeCode,
                             @NotBlank @Size(max = 2000) String factsSummary, @NotNull LocalDateTime occurredAt,
                             @NotNull @Size(max = 10) List<@Pattern(regexp = "obj_[0-9a-f]{32}") String> fileRefs) { }
    public record Disposition(@NotNull @PositiveOrZero Long expectedVersion,
                              @NotBlank @Pattern(regexp = "CONTINUE|PAUSE|CANNOT_CONTINUE") String conclusionCode,
                              @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Rectification(@NotNull @PositiveOrZero Long expectedVersion,
                                @NotBlank @Size(max = 2000) String requirementSummary, @NotNull Boolean evidenceRequired,
                                @NotNull LocalDateTime dueAt,
                                @Pattern(regexp = "30M|1H|2H|BEFORE_CLOSE|CUSTOM") String relativePresetCode) {
        public Rectification(Long expectedVersion, String requirementSummary, Boolean evidenceRequired, LocalDateTime dueAt) {
            this(expectedVersion, requirementSummary, evidenceRequired, dueAt, null);
        }
    }
    public record Submission(@NotNull @PositiveOrZero Long expectedVersion,
                             @NotBlank @Size(max = 2000) String explanation,
                             @NotNull @Size(max = 10) List<@Pattern(regexp = "obj_[0-9a-f]{32}") String> fileRefs) { }
    public record Review(@NotNull @PositiveOrZero Long expectedVersion,
                         @NotBlank @Pattern(regexp = "CLOSE|CONTINUE_RECTIFICATION") String conclusionCode,
                         @NotBlank @Size(max = 1000) String reasonSummary) { }
    public record Deadline(@NotNull @PositiveOrZero Long expectedVersion, @NotNull LocalDateTime dueAt,
                            @NotBlank @Size(max = 1000) String reasonSummary) { }
}
