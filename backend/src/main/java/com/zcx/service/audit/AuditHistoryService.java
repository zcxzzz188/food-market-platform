package com.zcx.service.audit;

import com.zcx.domain.dto.audit.AuditHistoryQueryDTO;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;

/** 三条资源限定历史查询，不提供全量审计导出。 */
public interface AuditHistoryService {

    AuditViews.HistoryListVO memberHistory(SecurityPrincipal principal,
                                                         String organizerRef,
                                                         String memberRef,
                                                         AuditHistoryQueryDTO query);

    AuditViews.HistoryListVO authorizationHistory(SecurityPrincipal principal,
                                                                String marketRef,
                                                                String authorizationRef,
                                                                AuditHistoryQueryDTO query);

    AuditViews.HistoryListVO assignmentHistory(SecurityPrincipal principal,
                                                             String marketRef,
                                                             String assignmentRef,
                                                             AuditHistoryQueryDTO query);
}
