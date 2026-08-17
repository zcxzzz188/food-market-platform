package com.zcx.service.audit;

import com.zcx.common.api.PageResponse;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import java.time.LocalDateTime;

/** 三条资源限定历史查询，不提供全量审计导出。 */
public interface AuditHistoryService {

    PageResponse<AuditViews.HistoryEntry> memberHistory(SecurityPrincipal principal,
                                                         String organizerRef,
                                                         String memberRef,
                                                         String after,
                                                         Integer size,
                                                         LocalDateTime from,
                                                         LocalDateTime to,
                                                         String action);

    PageResponse<AuditViews.HistoryEntry> authorizationHistory(SecurityPrincipal principal,
                                                                String marketRef,
                                                                String authorizationRef,
                                                                String after,
                                                                Integer size,
                                                                LocalDateTime from,
                                                                LocalDateTime to,
                                                                String action);

    PageResponse<AuditViews.HistoryEntry> assignmentHistory(SecurityPrincipal principal,
                                                             String marketRef,
                                                             String assignmentRef,
                                                             String after,
                                                             Integer size,
                                                             LocalDateTime from,
                                                             LocalDateTime to,
                                                             String action);
}
