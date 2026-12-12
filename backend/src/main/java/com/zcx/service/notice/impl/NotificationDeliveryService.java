package com.zcx.service.notice.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.notice.NotificationChannelDelivery;
import com.zcx.domain.query.notice.NotificationResponsibilityScope;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.mapper.identity.RevocationCascadeMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.notice.NotificationMapper;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ScopeGuard;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.EmailChannelClient;
import com.zcx.service.notice.NoticeService.NotificationCommand;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.List;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 邮件网络调用前后各自短事务；先进入撤权互斥，再取父行、账号和通知行。 */
@Service
@Lazy
public class NotificationDeliveryService {
    private final NotificationMapper mapper;
    private final RevocationCascadeMapper boundary;
    private final UserAccountMapper accounts;
    private final RequiredAuditService audits;
    private final ExternalRefGenerator refs;
    private final ScopeGuard scopeGuard;

    public NotificationDeliveryService(NotificationMapper mapper, RevocationCascadeMapper boundary,
            UserAccountMapper accounts, RequiredAuditService audits, ExternalRefGenerator refs, ScopeGuard scopeGuard) {
        this.mapper=mapper; this.boundary=boundary; this.accounts=accounts; this.audits=audits; this.refs=refs;
        this.scopeGuard=scopeGuard;
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public Notification create(NotificationCommand command) {
        serialize();
        LocalDateTime now=now();
        Notification item=new Notification();
        item.setNotificationRef(refs.generate("notif"));
        item.setRecipientAccountId(command.recipientAccountId());
        item.setOrganizerId(command.organizerId()); item.setMarketId(command.marketId());
        item.setSourceEventKey(command.sourceEventKey()); item.setNotificationTypeCode(command.notificationTypeCode());
        item.setTitle(command.title()); item.setSummary(command.summary()); item.setAvailableAt(now);
        item.setDeliveryStateCode("AVAILABLE"); item.setReachStateCode("DELIVERED");
        item.setSentAt(now); item.setDeliveredAt(now);
        item.setActionPath(command.actionPath()==null || command.actionPath().isBlank()?null:command.actionPath().trim()); item.setDueAt(command.dueAt());
        item.setOwnerAccountId(command.ownerAccountId()!=null?command.ownerAccountId():command.createdByAccountId());
        item.setFollowupStatusCode("NONE"); item.setCreatedByAccountId(command.createdByAccountId());
        item.setCreatedAt(now); item.setUpdatedAt(now); item.setVersion(0L);
        NotificationResponsibilityScope scope=lockScope(item);
        Long previous=item.getOwnerAccountId();
        item.setOwnerAccountId(currentOwner(item,scope,now));
        if(mapper.insert(item)!=1) { throw ApiExceptions.dependencyUnavailable(); }
        recordOwnerChange(item,scope,previous,now);
        UserAccount recipient=accounts.selectContactById(item.getRecipientAccountId());
        NotificationChannelDelivery inApp=new NotificationChannelDelivery();
        inApp.setDeliveryRef(refs.generate("ndlv")); inApp.setNotificationId(item.getId()); inApp.setChannelCode("IN_APP");
        inApp.setRecipientAddress(recipient==null?null:recipient.getAccountRef()); inApp.setStatusCode("DELIVERED");
        inApp.setAttemptCount(1); inApp.setProviderResponse("已送达站内通知收件箱；不代表收件人已阅读或已行动。");
        inApp.setSentAt(now); inApp.setDeliveredAt(now); inApp.setCreatedAt(now); inApp.setUpdatedAt(now);
        if(mapper.insertChannelDelivery(inApp)!=1) { throw ApiExceptions.dependencyUnavailable(); }
        return item;
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public void finish(String ref, String toEmail, EmailChannelClient.EmailDeliveryResult result) {
        serialize();
        Notification item=lockCurrent(ref,null).item();
        LocalDateTime now=now();
        recordEmailChannel(item,toEmail,result,now);
        if(!result.succeeded() && mapper.markFollowupPending(item.getId(),now)!=1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    /** 人工跟进加入调用方事务，协调锁必须覆盖判权、更新和必要审计直至提交。 */
    @Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
    public void prepareFollowup(SecurityPrincipal principal, String ref) {
        serialize();
        lockCurrent(ref,principal.accountId());
    }

    /** 授权与通知快照在短事务中取得；返回后才允许调用邮件网络。 */
    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public RetryAttempt prepareRetry(SecurityPrincipal principal, String ref) {
        serialize();
        FollowupAccess access=followupAccess(principal.accountId());
        if(access==null) { throw ApiExceptions.forbidden(); }
        lockCurrent(ref,principal.accountId());
        Notification item=mapper.selectFollowupByRefForUpdate(ref,principal.accountId(),access.organizerId(),
                access.platformAdmin(),access.platformReviewer(),access.organizerAdmin(),now());
        if(item==null) { throw ApiExceptions.notFound(); }
        return new RetryAttempt(item,access.roleCode());
    }

    /** 发送事实必须提交；调用人失权只影响自动完成和返回可见性，不能回滚已发生的发送。 */
    @Transactional(propagation=Propagation.REQUIRES_NEW, rollbackFor=Exception.class)
    public RetryResult finishRetry(SecurityPrincipal principal, RetryAttempt attempt, String toEmail,
            EmailChannelClient.EmailDeliveryResult result) {
        serialize();
        LockedNotification locked=lockCurrent(attempt.item().getNotificationRef(),principal.accountId());
        Notification item=locked.item();
        LocalDateTime now=now();
        recordEmailChannel(item,toEmail,result,now);
        FollowupAccess access=remainingAccess(principal.accountId());
        NotificationRecord view=access==null?null:mapper.selectFollowupViewForRetry(item.getNotificationRef(),
                principal.accountId(),access.organizerId(),access.platformAdmin(),access.platformReviewer(),access.organizerAdmin(),now);
        // 发送期间的已读、确认、人工处理或责任交接均有新版本，不得用旧快照完成跟进。
        if(result.succeeded() && view!=null && "PENDING".equals(item.getFollowupStatusCode())
                && Objects.equals(item.getVersion(),attempt.item().getVersion())
                && Objects.equals(item.getOwnerAccountId(),attempt.item().getOwnerAccountId())) {
            if(mapper.resolveFollowup(item.getId(),item.getVersion(),"EMAIL_RETRIED",
                    "责任人重新触发邮件投递并获邮件服务器受理（仍待收件人阅读与确认）。",
                    principal.accountId(),now,now)!=1) { throw ApiExceptions.concurrencyConflict(); }
            view=mapper.selectFollowupViewForRetry(item.getNotificationRef(),principal.accountId(),access.organizerId(),
                    access.platformAdmin(),access.platformReviewer(),access.organizerAdmin(),now);
        }
        String reason=result.succeeded()?result.providerResponse():result.failureReason();
        audits.record(new AuditEvent(refs.generate("evt"),"HUMAN",principal.accountId(),attempt.roleCode(),
                locked.scope().organizerId(),locked.scope().marketId(),
                result.succeeded()?"NOTICE_EMAIL_RETRIED":"NOTICE_EMAIL_RETRY_FAILED","NOTIFICATION",item.getNotificationRef(),
                "SUCCESS",null,reason==null?null:reason.substring(0,Math.min(500,reason.length())),
                null,null,null,"NOTIFICATION",item.getNotificationRef(),now));
        return new RetryResult(view,view==null?List.of():mapper.selectChannelDeliveriesByNotificationIds(List.of(item.getId())),now);
    }

    private LockedNotification lockCurrent(String ref, Long actorAccountId) {
        Notification observed=mapper.selectDelivery(ref,false);
        if(observed==null) { throw ApiExceptions.notFound(); }
        NotificationResponsibilityScope scope=lockScope(observed);
        if(actorAccountId!=null) { mapper.lockResponsibilityAccount(actorAccountId); }
        LocalDateTime now=now();
        Long owner=currentOwner(observed,scope,now);
        Notification item=mapper.selectDelivery(ref,true);
        if(item==null) { throw ApiExceptions.notFound(); }
        Long previous=item.getOwnerAccountId();
        if(!Objects.equals(previous,owner)) {
            if(mapper.updateDeliveryOwner(item.getId(),item.getVersion(),owner,now)!=1) { throw ApiExceptions.concurrencyConflict(); }
            item.setOwnerAccountId(owner); item.setVersion(item.getVersion()+1);
            recordOwnerChange(item,scope,previous,now);
        }
        return new LockedNotification(item,scope);
    }

    private FollowupAccess followupAccess(Long accountId) {
        ScopeGuard.RoleContext role=scopeGuard.resolveRole(accountId);
        if(RoleCodes.FOOD_MERCHANT.equals(role.roleCode())) { return null; }
        boolean admin=RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode());
        Long organizer=(admin || RoleCodes.ORGANIZER_STAFF.equals(role.roleCode()))
                ?role.currentMembers().get(0).getOrganizerId():null;
        return new FollowupAccess(organizer,RoleCodes.PLATFORM_ADMIN.equals(role.roleCode()),
                RoleCodes.PLATFORM_CERT_REVIEWER.equals(role.roleCode()),admin,role.roleCode());
    }

    private FollowupAccess remainingAccess(Long accountId) {
        try { return followupAccess(accountId); }
        catch(BusinessException failure) {
            if(failure.getErrorCode()==ErrorCode.UNAUTHENTICATED || failure.getErrorCode()==ErrorCode.CONTEXT_UNAVAILABLE) { return null; }
            throw failure;
        }
    }

    public record RetryAttempt(Notification item, String roleCode) {}
    public record RetryResult(NotificationRecord view, List<NotificationChannelDelivery> channels, LocalDateTime readAt) {}
    private record LockedNotification(Notification item, NotificationResponsibilityScope scope) {}
    private record FollowupAccess(Long organizerId, boolean platformAdmin, boolean platformReviewer,
                                  boolean organizerAdmin, String roleCode) {}

    private void serialize() {
        if(boundary.serializeAccessChanges()==null) { throw ApiExceptions.dependencyUnavailable(); }
    }

    private NotificationResponsibilityScope lockScope(Notification item) {
        NotificationResponsibilityScope scope=mapper.responsibilityScope(item.getOrganizerId(),item.getMarketId(),
                item.getNotificationTypeCode(),item.getSourceEventKey());
        if(scope==null) { scope=new NotificationResponsibilityScope(null,null,null); }
        if((item.getOrganizerId()!=null && !item.getOrganizerId().equals(scope.organizerId()))
                || (item.getMarketId()!=null && !item.getMarketId().equals(scope.marketId()))) {
            throw ApiExceptions.dependencyUnavailable();
        }
        // 已知活动来源解析失败时拒绝通知，不能把空收件范围当成平台治理范围。
        String source=item.getSourceEventKey();
        if(scope.organizerId()==null && source!=null
                && (source.startsWith("ADMISSION:") || source.startsWith("TODO:ADMISSION:")
                    || source.startsWith("ONSITE:") || source.startsWith("HOST:ONSITE:"))) {
            throw ApiExceptions.dependencyUnavailable();
        }
        if(scope.marketId()!=null && boundary.lockMarket(scope.marketId())==null) { throw ApiExceptions.notFound(); }
        if(scope.organizerId()!=null && boundary.lockOrganizer(scope.organizerId())==null) { throw ApiExceptions.notFound(); }
        return scope;
    }

    private Long currentOwner(Notification item, NotificationResponsibilityScope scope, LocalDateTime now) {
        Long candidate=item.getOwnerAccountId();
        if(candidate==null) { return null; }
        mapper.lockResponsibilityAccount(candidate);
        if(mapper.validResponsibilityOwner(candidate,scope.organizerId(),scope.marketId(),authorizationScope(item),
                scope.merchantAccountId(),item.getRecipientAccountId(),now)) { return candidate; }
        Long replacement=boundary.replacement(scope.organizerId(),candidate,now);
        if(replacement==null || mapper.lockResponsibilityAccount(replacement)==null
                || !mapper.validResponsibilityOwner(replacement,scope.organizerId(),scope.marketId(),authorizationScope(item),
                    scope.merchantAccountId(),item.getRecipientAccountId(),now)) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
        return replacement;
    }

    private String authorizationScope(Notification item) {
        String type=item.getNotificationTypeCode(); String source=item.getSourceEventKey();
        if("ACTIVITY_ADMISSION".equals(type) || ("TODO_REVIEW_REMINDER".equals(type)
                && source!=null && source.startsWith("TODO:ADMISSION:"))) { return "APPLICATION_REVIEW_ASSIST"; }
        if(type!=null && (type.startsWith("ONSITE") || type.startsWith("RECTIFICATION") || type.startsWith("PRE_EVENT")
                || ("TODO_REVIEW_REMINDER".equals(type) && source!=null && source.startsWith("HOST:ONSITE:")))) {
            return "ONSITE_OPERATION_ASSIST";
        }
        return null;
    }

    private void recordOwnerChange(Notification item, NotificationResponsibilityScope scope, Long previous, LocalDateTime now) {
        if(Objects.equals(previous,item.getOwnerAccountId())) { return; }
        audits.record(new AuditEvent(refs.generate("evt"),"SYSTEM",null,null,scope.organizerId(),scope.marketId(),
                "NOTICE_FOLLOWUP_OWNER_REVALIDATED","NOTIFICATION",item.getNotificationRef(),"SUCCESS","ACCESS_REVOKED",
                "跟进责任已按当前权限重新承接。",null,null,null,"NOTIFICATION",item.getNotificationRef(),now));
    }

    private LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }

    @Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
    public void recordEmailChannel(Notification item, String toEmail, EmailChannelClient.EmailDeliveryResult result, LocalDateTime now) {
        NotificationChannelDelivery existing=mapper.selectChannelDelivery(item.getId(),"EMAIL");
        if(existing==null) {
            NotificationChannelDelivery email=new NotificationChannelDelivery();
            email.setDeliveryRef(refs.generate("ndlv")); email.setNotificationId(item.getId()); email.setChannelCode("EMAIL");
            email.setRecipientAddress(toEmail); email.setStatusCode(result.statusCode()); email.setAttemptCount(1);
            email.setProviderResponse(result.providerResponse()); email.setFailureCode(result.failureCode()); email.setFailureReason(result.failureReason());
            email.setSentAt(result.sentAt()!=null?result.sentAt():now); email.setDeliveredAt(result.deliveredAt());
            email.setCreatedAt(now); email.setUpdatedAt(now); mapper.insertChannelDelivery(email);
        } else {
            existing.setRecipientAddress(toEmail); existing.setStatusCode(result.statusCode());
            existing.setAttemptCount((existing.getAttemptCount()==null?0:existing.getAttemptCount())+1);
            existing.setProviderResponse(result.providerResponse()); existing.setFailureCode(result.failureCode()); existing.setFailureReason(result.failureReason());
            existing.setSentAt(result.sentAt()!=null?result.sentAt():now); existing.setDeliveredAt(result.deliveredAt());
            existing.setUpdatedAt(now); mapper.updateChannelDelivery(existing);
        }
    }
}
