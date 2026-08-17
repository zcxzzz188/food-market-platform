package com.zcx.domain.dto.common;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 待办处理的乐观锁请求。 */
public record ExpectedVersionRequest(@NotNull @PositiveOrZero Long expectedVersion) {
}
