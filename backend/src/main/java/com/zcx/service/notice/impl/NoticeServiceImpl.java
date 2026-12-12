package com.zcx.service.notice.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.config.NotificationMailProperties;
import com.zcx.domain.dto.notice.NoticeRequests;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.notice.NotificationChannelDelivery;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.notice.NotificationMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ScopeGuard;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.EmailChannelClient;
import com.zcx.service.notice.NoticeService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知不是业务事实或关键待办的替代；它只在提交后独立创建。
 * 明确区分已发送(SENT)、已送达(DELIVERED)、已读(READ)、已确认(CONFIRMED)与发送失败(FAILED)，
 * 邮件或渠道失败时转入责任人跟进（人工联系或可转发任务卡兜底）。
 */
@Service
@Lazy
public class NoticeServiceImpl implements NoticeService {

    private static final Set<String> VALID_REACH_STATES = Set.of("SENT", "DELIVERED", "READ", "CONFIRMED", "FAILED");
    private static final Set<String> VALID_FOLLOWUP_STATUSES = Set.of("PENDING", "RESOLVED");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]+$");
    private static final String SMS_WECHAT_NOTICE =
            "站内通知与邮件通道已启用；短信（SMS）与微信服务号模板消息需另行配置外部服务商凭证（详见交付报告）后接入，当前失败消息请使用人工联系或可转发任务卡兜底。";

    @jakarta.annotation.Resource
    private NotificationDeliveryService delivery;

    private final NotificationMapper notificationMapper;
    private final ScopeGuard scopeGuard;
    private final ExternalRefGenerator externalRefGenerator;
    private final UserAccountMapper userAccountMapper;
    private final EmailChannelClient emailChannelClient;
    private final NotificationMailProperties mailProperties;
    private final RequiredAuditService requiredAuditService;

    @Autowired
    public NoticeServiceImpl(NotificationMapper notificationMapper,
                             ScopeGuard scopeGuard,
                             ExternalRefGenerator externalRefGenerator,
                             UserAccountMapper userAccountMapper,
                             EmailChannelClient emailChannelClient,
                             NotificationMailProperties mailProperties,
                             RequiredAuditService requiredAuditService) {
        this.notificationMapper = notificationMapper;
        this.scopeGuard = scopeGuard;
        this.externalRefGenerator = externalRefGenerator;
        this.userAccountMapper = userAccountMapper;
        this.emailChannelClient = emailChannelClient;
        this.mailProperties = mailProperties;
        this.requiredAuditService = requiredAuditService;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void transferFollowupForRevocation(Notification item, Long nextAccountId, LocalDateTime now) {
        if (notificationMapper.transferFollowup(item.getId(),item.getVersion(),nextAccountId,now)!=1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    /** 兼容旧单测构造器。 */
    public NoticeServiceImpl(NotificationMapper notificationMapper,
                             ScopeGuard scopeGuard,
                             ExternalRefGenerator externalRefGenerator) {
        this(notificationMapper, scopeGuard, externalRefGenerator, null, null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public NoticeViews.NotificationListVO list(SecurityPrincipal principal, NotificationQueryDTO query) {
        String reachState = normalizeOptional(query.getReachState());
        if (reachState != null && !VALID_REACH_STATES.contains(reachState)) {
            throw ApiExceptions.invalidQuery("reachState 参数无效。");
        }
        VisibilityScope scope = resolveScope(principal);
        LocalDateTime now = nowUtc();
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<NotificationRecord> rows = reachState == null
                ? notificationMapper.listMine(principal.accountId(), scope.organizerId(),
                        scope.platformRole(), scope.organizerAdmin(), query.getUnread(), now)
                : notificationMapper.listMineByReachState(principal.accountId(), scope.organizerId(),
                        scope.platformRole(), scope.organizerAdmin(), query.getUnread(), reachState, now);
        PageInfo<NotificationRecord> page = new PageInfo<>(rows);
        Map<Long, List<NotificationChannelDelivery>> channelMap = loadChannels(rows);
        return new NoticeViews.NotificationListVO(
                rows.stream().map(row -> toView(row, channelMap.getOrDefault(row.getId(), List.of()), now)).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional
    public NoticeViews.Notification markRead(SecurityPrincipal principal, String notificationRef) {
        VisibilityScope scope = resolveScope(principal);
        LocalDateTime now = nowUtc();
        Notification item = notificationMapper.selectByRefAndAccountForUpdate(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), now);
        if (item == null) {
            throw ApiExceptions.notFound();
        }
        if (item.getReadAt() == null) {
            int updated = notificationMapper.markRead(item.getId(), principal.accountId(), item.getVersion(), now, now);
            if (updated != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
        }
        NotificationRecord view = notificationMapper.selectViewByRefAndAccount(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), nowUtc());
        if (view == null) {
            throw ApiExceptions.notFound();
        }
        return toView(view, loadChannels(List.of(view)).getOrDefault(view.getId(), List.of()), nowUtc());
    }

    @Override
    @Transactional
    public NoticeViews.Notification confirm(SecurityPrincipal principal,
                                            String notificationRef,
                                            NoticeRequests.Confirm request) {
        VisibilityScope scope = resolveScope(principal);
        LocalDateTime now = nowUtc();
        Notification item = notificationMapper.selectByRefAndAccountForUpdate(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), now);
        if (item == null) {
            throw ApiExceptions.notFound();
        }
        String note = request == null ? null : normalizeOptional(request.confirmNote());
        if (item.getConfirmedAt() == null) {
            int updated = notificationMapper.markConfirmed(item.getId(), principal.accountId(),
                    item.getVersion(), now, note, now);
            if (updated != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            recordAudit(principal, scope.roleCode(), item.getOrganizerId(), item.getMarketId(),
                    "NOTICE_CONFIRMED", item.getNotificationRef(), note == null ? "CONFIRMED" : note);
        }
        NotificationRecord view = notificationMapper.selectViewByRefAndAccount(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), nowUtc());
        if (view == null) {
            throw ApiExceptions.notFound();
        }
        return toView(view, loadChannels(List.of(view)).getOrDefault(view.getId(), List.of()), nowUtc());
    }

    @Override
    @Transactional(readOnly = true)
    public NoticeViews.NotificationListVO listFollowups(SecurityPrincipal principal, NotificationQueryDTO query) {
        VisibilityScope scope = resolveFollowupScope(principal);
        String followupStatus = normalizeOptional(query.getFollowupStatus());
        if (followupStatus != null && !VALID_FOLLOWUP_STATUSES.contains(followupStatus)) {
            throw ApiExceptions.invalidQuery("followupStatus 参数无效。");
        }
        LocalDateTime now = nowUtc();
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<NotificationRecord> rows = notificationMapper.listFollowups(
                principal.accountId(), scope.organizerId(), scope.platformAdmin(), scope.platformReviewer(),
                scope.organizerAdmin(), followupStatus, now);
        PageInfo<NotificationRecord> page = new PageInfo<>(rows);
        Map<Long, List<NotificationChannelDelivery>> channelMap = loadChannels(rows);
        return new NoticeViews.NotificationListVO(
                rows.stream().map(row -> toView(row, channelMap.getOrDefault(row.getId(), List.of()), now)).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public NoticeViews.Notification retryEmail(SecurityPrincipal principal, String notificationRef) {
        NotificationDeliveryService.RetryAttempt attempt=delivery.prepareRetry(principal,notificationRef);
        Notification item=attempt.item();
        UserAccount recipient = userAccountMapper == null ? null : userAccountMapper.selectContactById(item.getRecipientAccountId());
        String toEmail = recipient == null ? null : normalizeOptional(recipient.getContactEmail());
        EmailChannelClient.EmailDeliveryResult result = attemptEmail(item, toEmail);
        NotificationDeliveryService.RetryResult completed=delivery.finishRetry(principal,attempt,toEmail,result);
        // 邮件结果已由独立短事务提交；失权后的拒绝不能撤销渠道事实。
        if(completed.view()==null) { throw ApiExceptions.notFound(); }
        return toView(completed.view(),completed.channels(),completed.readAt());
    }

    @Override
    @Transactional
    public NoticeViews.Notification recordFollowup(SecurityPrincipal principal,
                                                   String notificationRef,
                                                   NoticeRequests.Followup request) {
        delivery.prepareFollowup(principal, notificationRef);
        VisibilityScope scope = resolveFollowupScope(principal);
        LocalDateTime now = nowUtc();
        Notification item = notificationMapper.selectFollowupByRefForUpdate(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformAdmin(), scope.platformReviewer(), scope.organizerAdmin(), now);
        if (item == null) {
            throw ApiExceptions.notFound();
        }
        int updated = notificationMapper.resolveFollowup(item.getId(), item.getVersion(),
                request.channelCode(), request.followupNote().trim(), principal.accountId(), now, now);
        if (updated != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        recordAudit(principal, scope.roleCode(), item.getOrganizerId(), item.getMarketId(),
                "NOTICE_FOLLOWUP_RESOLVED", item.getNotificationRef(),
                request.channelCode() + ":" + request.followupNote().trim());
        NotificationRecord view = notificationMapper.selectFollowupViewByRef(notificationRef, principal.accountId(),
                scope.organizerId(), scope.platformAdmin(), scope.platformReviewer(), scope.organizerAdmin(), nowUtc());
        if (view == null) {
            throw ApiExceptions.notFound();
        }
        return toView(view, loadChannels(List.of(view)).getOrDefault(view.getId(), List.of()), nowUtc());
    }

    @Override
    @Transactional(readOnly = true)
    public NoticeViews.ContactSettings getContactSettings(SecurityPrincipal principal) {
        scopeGuard.resolveApprovedRole(principal.accountId());
        UserAccount account = userAccountMapper == null ? null : userAccountMapper.selectContactById(principal.accountId());
        if (account == null) {
            throw ApiExceptions.notFound();
        }
        return new NoticeViews.ContactSettings(
                account.getAccountRef(),
                account.getContactEmail(),
                account.isEmailNotificationEnabled(),
                emailChannelClient != null && emailChannelClient.isConfigured(),
                SMS_WECHAT_NOTICE);
    }

    @Override
    @Transactional
    public NoticeViews.ContactSettings updateContactSettings(SecurityPrincipal principal,
                                                             NoticeRequests.ContactSettings request) {
        ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
        String email = normalizeOptional(request.contactEmail());
        if (email != null && !EMAIL_PATTERN.matcher(email).matches()) {
            throw ApiExceptions.validation("联系邮箱格式无效，请输入标准邮箱地址且不得包含换行或空格。");
        }
        boolean enabled = Boolean.TRUE.equals(request.emailNotificationEnabled());
        LocalDateTime now = nowUtc();
        if (userAccountMapper == null || userAccountMapper.updateContactSettings(principal.accountId(), email, enabled, now) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        recordAudit(principal, role.roleCode(), null, null, "CONTACT_SETTINGS_UPDATED",
                principal.accountRef(), "emailEnabled=" + enabled);
        return getContactSettings(principal);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void createPostCommitNotification(NotificationCommand command) {
        Notification item=delivery.create(command);
        UserAccount recipient=userAccountMapper.selectContactById(command.recipientAccountId());
        if(recipient==null || recipient.isEmailNotificationEnabled()) {
            String toEmail=recipient==null?null:normalizeOptional(recipient.getContactEmail());
            EmailChannelClient.EmailDeliveryResult result=attemptEmail(item,toEmail);
            delivery.finish(item.getNotificationRef(),toEmail,result);
        }
    }

    private EmailChannelClient.EmailDeliveryResult attemptEmail(Notification item, String toEmail) {
        if (emailChannelClient == null) {
            LocalDateTime now = nowUtc();
            return new EmailChannelClient.EmailDeliveryResult("FAILED", null, "EMAIL_CLIENT_UNAVAILABLE",
                    "邮件发送器未装配，请责任人人工跟进。", now, null);
        }
        String actionUrl = buildActionUrl(item.getActionPath());
        return emailChannelClient.send(new EmailChannelClient.EmailMessage(
                item.getNotificationRef(), toEmail, item.getTitle(), item.getSummary(), actionUrl, item.getDueAt()));
    }

    private Map<Long, List<NotificationChannelDelivery>> loadChannels(List<NotificationRecord> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> ids = rows.stream().map(NotificationRecord::getId).filter(id -> id != null).distinct().toList();
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<NotificationChannelDelivery> all = notificationMapper.selectChannelDeliveriesByNotificationIds(ids);
        if (all == null || all.isEmpty()) {
            return Collections.emptyMap();
        }
        return all.stream().collect(Collectors.groupingBy(NotificationChannelDelivery::getNotificationId));
    }

    private VisibilityScope resolveScope(SecurityPrincipal principal) {
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        boolean platformAdmin = RoleCodes.PLATFORM_ADMIN.equals(role.roleCode());
        boolean platformReviewer = RoleCodes.PLATFORM_CERT_REVIEWER.equals(role.roleCode());
        boolean organizerAdmin = RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode());
        boolean organizerRole = organizerAdmin || RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
        Long organizerId = organizerRole && role.currentMembers() != null && !role.currentMembers().isEmpty()
                ? role.currentMembers().get(0).getOrganizerId() : null;
        return new VisibilityScope(organizerId, platformAdmin, platformReviewer, organizerAdmin, role.roleCode());
    }

    private VisibilityScope resolveFollowupScope(SecurityPrincipal principal) {
        VisibilityScope scope = resolveScope(principal);
        if (RoleCodes.FOOD_MERCHANT.equals(scope.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return scope;
    }

    private NoticeViews.Notification toView(NotificationRecord row,
                                            List<NotificationChannelDelivery> deliveries,
                                            LocalDateTime now) {
        IdentityViews.ResourceRef target = row.getMarketRef() == null
                ? null : new IdentityViews.ResourceRef("market", row.getMarketRef());
        String reachState = row.getReachStateCode();
        if (reachState == null) {
            if ("DELIVERY_FAILED".equals(row.getDeliveryStateCode())) {
                reachState = "FAILED";
            } else if (row.getConfirmedAt() != null) {
                reachState = "CONFIRMED";
            } else if (row.getReadAt() != null) {
                reachState = "READ";
            } else {
                reachState = "DELIVERED";
            }
        }
        LocalDateTime sentAt = row.getSentAt() != null ? row.getSentAt() : row.getAvailableAt();
        LocalDateTime deliveredAt = row.getDeliveredAt() != null
                ? row.getDeliveredAt()
                : ("FAILED".equals(reachState) ? null : row.getAvailableAt());
        boolean overdue = row.getDueAt() != null && row.getConfirmedAt() == null && now.isAfter(row.getDueAt());
        boolean dueSoon = row.getDueAt() != null && !overdue && Duration.between(now, row.getDueAt()).toMinutes() <= 60;
        String followupStatus = row.getFollowupStatusCode() == null ? "NONE" : row.getFollowupStatusCode();
        List<NoticeViews.ChannelDelivery> channelViews = deliveries == null ? List.of()
                : deliveries.stream().map(d -> new NoticeViews.ChannelDelivery(
                        d.getDeliveryRef(), d.getChannelCode(), d.getStatusCode(), d.getRecipientAddress(),
                        d.getAttemptCount() == null ? 1 : d.getAttemptCount(),
                        d.getProviderResponse(), d.getFailureCode(), d.getFailureReason(),
                        d.getSentAt(), d.getDeliveredAt())).toList();
        return new NoticeViews.Notification(
                row.getNotificationRef(),
                row.getNotificationTypeCode(),
                row.getTitle(),
                row.getSummary(),
                target,
                row.getAvailableAt(),
                row.getReadAt(),
                reachState,
                sentAt,
                deliveredAt,
                row.getConfirmedAt(),
                row.getConfirmNote(),
                row.getActionPath(),
                row.getDueAt(),
                dueSoon,
                overdue,
                followupStatus,
                row.getFollowupChannelCode(),
                row.getFollowupNote(),
                row.getFollowupAt(),
                row.getRecipientAccountRef(),
                row.getRecipientLoginIdentifier(),
                buildTaskCardText(row),
                channelViews);
    }

    private String buildTaskCardText(NotificationRecord row) {
        StringBuilder sb = new StringBuilder();
        sb.append("【市集任务提醒】").append(row.getTitle());
        if (row.getSummary() != null && !row.getSummary().isBlank()) {
            sb.append("\n事项说明：").append(row.getSummary());
        }
        if (row.getDueAt() != null) {
            sb.append("\n截止时间（UTC）：").append(row.getDueAt());
        }
        String url = buildActionUrl(row.getActionPath());
        if (url != null) {
            sb.append("\n直达处理：").append(url);
        }
        sb.append("\n提醒编号：").append(row.getNotificationRef());
        sb.append("\n（请打开后点击“已确认”以便责任人核实已收悉）");
        return sb.toString();
    }

    private String buildActionUrl(String actionPath) {
        if (actionPath == null || actionPath.isBlank()) {
            return null;
        }
        String base = mailProperties == null || mailProperties.getPublicBaseUrl() == null || mailProperties.getPublicBaseUrl().isBlank()
                ? "http://127.0.0.1:5173" : mailProperties.getPublicBaseUrl().replaceAll("/+$", "");
        if (actionPath.startsWith("http://") || actionPath.startsWith("https://")) {
            return actionPath;
        }
        String normalized = actionPath.startsWith("/") ? actionPath : "/" + actionPath;
        return base + "/#" + normalized;
    }

    private void recordAudit(SecurityPrincipal principal, String roleCode, Long organizerId, Long marketId,
                             String actionCode, String targetRef, String reasonSummary) {
        if (requiredAuditService == null) {
            return;
        }
        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode,
                organizerId, marketId, actionCode, "NOTIFICATION", targetRef, "SUCCESS",
                null, reasonSummary == null ? null : reasonSummary.substring(0, Math.min(500, reasonSummary.length())),
                null, null, null, "NOTIFICATION", targetRef, nowUtc()));
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private record VisibilityScope(Long organizerId,
                                   boolean platformAdmin,
                                   boolean platformReviewer,
                                   boolean organizerAdmin,
                                   String roleCode) {
        boolean platformRole() {
            return platformAdmin || platformReviewer;
        }
    }
}
