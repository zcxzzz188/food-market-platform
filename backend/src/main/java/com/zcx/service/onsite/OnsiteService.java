package com.zcx.service.onsite;

import com.zcx.domain.dto.onsite.OnsiteRequests;
import com.zcx.domain.vo.onsite.OnsiteViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;
import java.util.List;

public interface OnsiteService {
    List<OnsiteViews.AccessibleMarket> accessibleMarkets(SecurityPrincipal p);
    List<OnsiteViews.AllocationCandidate> allocationCandidates(SecurityPrincipal p, String marketRef);
    OnsiteViews.LookupResult lookup(SecurityPrincipal p, String marketRef, String code);
    OnsiteViews.Policy policy(SecurityPrincipal p, String marketRef);
    ServiceResult<OnsiteViews.Policy> setPolicy(SecurityPrincipal p, String marketRef, OnsiteRequests.DeadlinePolicy request, String key);
    OnsiteViews.Page<OnsiteViews.Booth> booths(SecurityPrincipal p, String marketRef, OnsiteRequests.Query query);
    ServiceResult<OnsiteViews.Booth> createBooth(SecurityPrincipal p, String marketRef, OnsiteRequests.Booth request, String key);
    ServiceResult<OnsiteViews.Participation> allocate(SecurityPrincipal p, String appRef, OnsiteRequests.Allocate request, String key);
    OnsiteViews.Participation get(SecurityPrincipal p, String ref);
    OnsiteViews.Page<OnsiteViews.Participation> mine(SecurityPrincipal p, OnsiteRequests.Query query);
    OnsiteViews.Page<OnsiteViews.Participation> list(SecurityPrincipal p, String marketRef, OnsiteRequests.ParticipationQuery query);
    ServiceResult<OnsiteViews.Participation> adjust(SecurityPrincipal p, String ref, OnsiteRequests.Allocate request, String key);
    ServiceResult<OnsiteViews.Participation> release(SecurityPrincipal p, String ref, OnsiteRequests.Command request, String key);
    ServiceResult<OnsiteViews.Participation> check(SecurityPrincipal p, String ref, OnsiteRequests.Command request, String key);
    ServiceResult<OnsiteViews.Participation> attend(SecurityPrincipal p, String ref, OnsiteRequests.Attendance request, String key);
    ServiceResult<OnsiteViews.Participation> confirmAttendance(SecurityPrincipal p, String ref, OnsiteRequests.AttendanceConfirmation request, String key);
    ServiceResult<OnsiteViews.Participation> disposition(SecurityPrincipal p, String ref, OnsiteRequests.Disposition request, String key);
    ServiceResult<OnsiteViews.Inspection> inspect(SecurityPrincipal p, String ref, OnsiteRequests.Inspection request, String key);
    OnsiteViews.Page<OnsiteViews.Inspection> inspections(SecurityPrincipal p, String ref, OnsiteRequests.Query query);
    ServiceResult<OnsiteViews.Rectification> rectify(SecurityPrincipal p, String inspectionRef, OnsiteRequests.Rectification request, String key);
    OnsiteViews.Rectification rectification(SecurityPrincipal p, String ref);
    OnsiteViews.Page<OnsiteViews.Rectification> rectifications(SecurityPrincipal p, String ref, OnsiteRequests.Query query);
    ServiceResult<OnsiteViews.Rectification> submit(SecurityPrincipal p, String ref, OnsiteRequests.Submission request, String key);
    ServiceResult<OnsiteViews.Rectification> review(SecurityPrincipal p, String ref, OnsiteRequests.Review request, String key);
    ServiceResult<OnsiteViews.Rectification> deadline(SecurityPrincipal p, String ref, OnsiteRequests.Deadline request, String key);
    ServiceResult<OnsiteViews.ReminderBatchResult> sendEntryReminders(SecurityPrincipal p, String marketRef, OnsiteRequests.ReminderRequest request, String key);
    ServiceResult<OnsiteViews.DueReminderResult> sendDueReminder(SecurityPrincipal p, String rectificationRef, OnsiteRequests.ReminderRequest request, String key);
    OnsiteViews.Page<OnsiteViews.Fact> history(SecurityPrincipal p, String ref, OnsiteRequests.Query query);
    byte[] evidence(SecurityPrincipal p, String ref, String factRef, String fileRef);
}
