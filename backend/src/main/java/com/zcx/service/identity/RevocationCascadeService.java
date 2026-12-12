package com.zcx.service.identity;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.entity.market.MarketAuthorization;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.mapper.identity.AuthRefreshTokenMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.mapper.identity.RevocationCascadeMapper;
import com.zcx.service.market.ReviewerAssignmentService;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.HashMap;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 权限变更先串行进入，再锁市集/组织父行、账号、成员；不与认证域互相调用。 */
@Service
@org.springframework.context.annotation.Lazy
@Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
public class RevocationCascadeService {
    private final RevocationCascadeMapper mapper;
    private final MarketAuthorizationMapper authorizations;
    private final ObjectProvider<ReviewerAssignmentService> assignments;
    private final AuthRefreshTokenMapper sessions;
    private final TodoService todos;
    private final NoticeService notices;
    private final RequiredAuditService audits;
    private final PostCommitSupportService postCommit;
    private final ExternalRefGenerator refs;
    private final UserAccountMapper accounts;
    private final OrganizerMemberMapper members;

    public record Parents(Set<Long> organizers,Set<Long> markets) { }

    public void serializeAccessChanges() {
        if(mapper.serializeAccessChanges()==null) { throw ApiExceptions.dependencyUnavailable(); }
    }

    public Parents lockAccountParents(Long account) {
        return lockParents(new TreeSet<>(mapper.accountOrganizations(account)));
    }

    public Parents lockOrganizationParents(Long organizer) {
        return lockParents(Set.of(organizer));
    }

    public Parents lockMarketParents(Long organizer,Long market) {
        if(mapper.lockMarket(market)==null || mapper.lockOrganizer(organizer)==null) { throw ApiExceptions.notFound(); }
        return new Parents(Set.of(organizer),Set.of(market));
    }

    private Parents lockParents(Set<Long> organizers) {
        var expected=new HashMap<Long,List<Long>>();
        Set<Long> marketIds=new TreeSet<>();
        for(Long organizer:new TreeSet<>(organizers)) {
            var ids=mapper.organizationMarkets(organizer); expected.put(organizer,ids); marketIds.addAll(ids);
        }
        for(Long market:marketIds) { if(mapper.lockMarket(market)==null) { throw ApiExceptions.concurrencyConflict(); } }
        for(Long organizer:new TreeSet<>(organizers)) { if(mapper.lockOrganizer(organizer)==null) { throw ApiExceptions.notFound(); } }
        // 父锁集合若在取锁前变化，拒绝本轮；不得持组织锁反向等待新增市集。
        try {
            for(Long organizer:organizers) {
                if(!expected.get(organizer).equals(mapper.currentOrganizationMarkets(organizer))) { throw ApiExceptions.concurrencyConflict(); }
            }
        } catch(org.springframework.dao.PessimisticLockingFailureException failure) {
            throw ApiExceptions.concurrencyConflict();
        }
        return new Parents(Set.copyOf(organizers),Set.copyOf(marketIds));
    }

    public void requireParents(Parents parents,Long organizer,Long market) {
        if((organizer!=null && !parents.organizers().contains(organizer)) || (market!=null && !parents.markets().contains(market))) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    public RevocationCascadeService(RevocationCascadeMapper mapper, MarketAuthorizationMapper authorizations,
            ObjectProvider<ReviewerAssignmentService> assignments, AuthRefreshTokenMapper sessions,
            TodoService todos, NoticeService notices, RequiredAuditService audits, PostCommitSupportService postCommit, ExternalRefGenerator refs,
            UserAccountMapper accounts, OrganizerMemberMapper members) {
        this.mapper=mapper; this.authorizations=authorizations; this.assignments=assignments; this.sessions=sessions;
        this.todos=todos; this.notices=notices; this.audits=audits; this.postCommit=postCommit; this.refs=refs;
        this.accounts=accounts; this.members=members;
    }

    public OrganizerMemberRecord lockMember(String ref, Long organizer) {
        OrganizerMemberRecord observed=members.selectByRefAndOrganizer(ref,organizer);
        if(observed==null) { throw ApiExceptions.notFound(); }
        var account=accounts.selectByAccountRefForShare(observed.getAccountRef());
        if(account==null || !"ACTIVE".equals(account.getAccountStatusCode())) { throw ApiExceptions.notFound(); }
        return members.selectRecordForUpdate(ref,organizer);
    }

    public void memberRevoked(SecurityPrincipal actor, OrganizerMember member, String actorRole,Parents parents) {
        requireParents(parents,member.getOrganizerId(),null);
        LocalDateTime now=LocalDateTime.now(ZoneOffset.UTC);
        for (MarketAuthorization authorization : mapper.authorizationsForUpdate(member.getId())) {
            requireParents(parents,authorization.getOrganizerId(),authorization.getMarketId());
            if (authorizations.revoke(authorization.getId(),authorization.getVersion(),actor.accountId(),now,
                    "MEMBER_REVOKED_CASCADE",now)!=1) { throw ApiExceptions.concurrencyConflict(); }
            audit(actor,actorRole,member.getOrganizerId(),authorization.getMarketId(),"MARKET_AUTHORIZATION_REVOKED",
                    "MARKET_AUTHORIZATION",authorization.getAuthorizationRef(),"MEMBER_REVOKED_CASCADE");
        }
        endAssignments(actor,member,null,actorRole,parents);
        transfer(actor,member.getAccountId(),member.getOrganizerId(),null,null,actorRole,parents);
        sessions.revokeAllActiveByAccount(member.getAccountId(),now,"MEMBER_REVOKED_CASCADE");
    }

    public void authorizationRevoked(SecurityPrincipal actor, OrganizerMember member, MarketAuthorization authorization, boolean staff,Parents parents) {
        if (staff && "APPLICATION_REVIEW_ASSIST".equals(authorization.getAuthorizationScopeCode())) {
            endAssignments(actor,member,authorization.getMarketId(),RoleCodes.ORGANIZER_ADMIN,parents);
        }
        transfer(actor,member.getAccountId(),member.getOrganizerId(),authorization.getMarketId(),
                authorization.getAuthorizationScopeCode(),RoleCodes.ORGANIZER_ADMIN,parents);
    }

    public void accountResponsibilities(SecurityPrincipal actor, Long account,Parents parents) {
        transfer(actor,account,null,null,null,RoleCodes.PLATFORM_ADMIN,parents);
    }

    private void endAssignments(SecurityPrincipal actor, OrganizerMember member, Long market, String actorRole,Parents parents) {
        LocalDateTime now=LocalDateTime.now(ZoneOffset.UTC);
        for (var assignment : mapper.assignmentsForUpdate(member.getId(),market)) {
            requireParents(parents,assignment.getOrganizerId(),assignment.getMarketId());
            assignments.getObject().endForRevocation(assignment,now);
            Long owner=owner(member.getOrganizerId(),member.getAccountId(),now);
            String event="REVOKED_ASSIGNMENT:"+assignment.getAssignmentRef();
            todos.createRequired(new TodoService.TodoCommand(owner,member.getOrganizerId(),assignment.getMarketId(),event,
                    "ACTIVITY_REVIEWER_REASSIGN_REQUIRED","活动审核责任需要重新指定","原责任人的权限已撤销，请显式指定新责任人。",null));
            audit(actor,actorRole,member.getOrganizerId(),assignment.getMarketId(),"ACTIVITY_REVIEWER_ENDED",
                    "ACTIVITY_REVIEWER_ASSIGNMENT",assignment.getAssignmentRef(),"ACCESS_REVOKED");
            postCommit.schedule(new PostCommitSupportService.CommittedEvent(event,List.of(new NoticeService.NotificationCommand(
                    owner,member.getOrganizerId(),assignment.getMarketId(),event,"ACTIVITY_REVIEWER_REASSIGN_REQUIRED",
                    "活动审核责任需要重新指定","原责任人的权限已撤销。",actor.accountId())),member.getOrganizerId(),assignment.getMarketId()));
        }
    }

    private void transfer(SecurityPrincipal actor, Long account, Long organizer, Long market, String scope, String actorRole,Parents parents) {
        LocalDateTime now=LocalDateTime.now(ZoneOffset.UTC);
        for (var old : mapper.pendingForUpdate(account,organizer,market,scope)) {
            requireParents(parents,old.getOrganizerId(),old.getMarketId());
            Long next=owner(old.getOrganizerId(),account,now);
            String nextRef=todos.transferForRevocation(old,next,now);
            audit(actor,actorRole,old.getOrganizerId(),old.getMarketId(),"ACCESS_REVOKED_TODO_TRANSFERRED","TODO",old.getTodoRef(),"to="+nextRef);
        }
        for (var notice:mapper.followupsForUpdate(account,organizer,market,scope)) {
            requireParents(parents,notice.getOrganizerId(),notice.getMarketId());
            Long next=owner(notice.getOrganizerId(),account,now);
            notices.transferFollowupForRevocation(notice,next,now);
            audit(actor,actorRole,notice.getOrganizerId(),notice.getMarketId(),"NOTICE_FOLLOWUP_TRANSFERRED","NOTIFICATION",notice.getNotificationRef(),"ACCESS_REVOKED");
        }
    }

    private Long owner(Long organizer, Long excluded, LocalDateTime now) {
        Long result=mapper.replacement(organizer,excluded,now);
        if (result==null) { throw ApiExceptions.requiredTodoUnavailable(); }
        return result;
    }

    private void audit(SecurityPrincipal actor,String role,Long organizer,Long market,String action,String type,String ref,String reason) {
        audits.record(new AuditEvent(refs.generate("evt"),"HUMAN",actor.accountId(),role,organizer,market,action,type,ref,
                "SUCCESS","ACCESS_REVOKED",reason,null,null,null,type,ref,LocalDateTime.now(ZoneOffset.UTC)));
    }
}
