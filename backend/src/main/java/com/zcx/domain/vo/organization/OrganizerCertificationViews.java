package com.zcx.domain.vo.organization;

import java.time.LocalDateTime;
import java.util.List;

/** 主办组织认证私有视图；材料原件只通过受审计的独立下载接口读取。 */
public final class OrganizerCertificationViews {

    private OrganizerCertificationViews() {
    }

    public record GovernanceEntry(Long organizerId,
                                  String organizerRef,
                                  String displayName,
                                  String currentEffectStatus,
                                  String currentCertificationRef,
                                  String currentCaseRef,
                                  LocalDateTime currentValidFrom,
                                  LocalDateTime currentValidUntil,
                                  String processKind,
                                  String processStatus,
                                  long version) {
    }

    public record Certification(String organizerRef,
                                String currentEffectStatus,
                                String currentCertificationRef,
                                String currentCaseRef,
                                LocalDateTime currentValidFrom,
                                LocalDateTime currentValidUntil,
                                String processKind,
                                String processStatus,
                                List<MaterialMetadata> materials,
                                long version,
                                boolean demoData) {
    }

    public record MaterialMetadata(String materialRef,
                                   String caseRef,
                                   String materialCode,
                                   String objectRef,
                                   String sha256,
                                   String mime,
                                   long sizeBytes) {
    }

    public record HistoryEntry(String historyRef,
                               String organizerRef,
                               String caseRef,
                               String fromEffectStatus,
                               String toEffectStatus,
                               String reasonCode,
                               String reason,
                               LocalDateTime occurredAt,
                               String auditRef) {
    }

    public record GovernanceListVO(List<GovernanceEntry> records,
                                   Long total,
                                   Integer pageNum,
                                   Integer pageSize,
                                   Integer pages) {
    }

    public record HistoryListVO(List<HistoryEntry> records,
                                Long total,
                                Integer pageNum,
                                Integer pageSize,
                                Integer pages) {
    }
}
