package com.zcx.domain.dto.closeout;

import jakarta.validation.constraints.*;
import java.util.List;

public final class CloseoutRequests {
    private CloseoutRequests() { }
    public record Query(@Min(1) Integer pageNum, @Min(1) @Max(100) Integer pageSize) {
        public Query { pageNum=pageNum==null?1:pageNum; pageSize=pageSize==null?10:pageSize; }
    }
    public record Command(@NotNull @PositiveOrZero Long expectedVersion,
                          @NotBlank @Size(max=1000) String reasonSummary) { }
    public record Publication(@NotNull @PositiveOrZero Long expectedVersion,
                              @Size(min=1,max=200) String merchantDisplayName,
                              @Size(min=1,max=200) String boothDisplayName,
                              @NotBlank @Size(max=1000) String basisSummary) { }
    public record PublicationDecision(@NotNull @PositiveOrZero Long expectedVersion,
                                      @NotBlank @Pattern(regexp="PUBLISH|WITHDRAW") String actionCode,
                                      @NotBlank @Size(max=1000) String reasonSummary) { }
    public record BatchPublish(@NotEmpty @Size(max=200) List<@NotBlank @Pattern(regexp="ons_[0-9a-f]{32}") String> onsiteRefs,
                               @NotBlank @Size(max=1000) String basisSummary) { }
    public record ConsentWithdraw(@NotBlank @Size(max=1000) String reasonSummary) { }
}
