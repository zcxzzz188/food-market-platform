package com.zcx.controller.notice;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.common.ExpectedVersionRequest;
import com.zcx.domain.dto.notice.NoticeRequests;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.dto.notice.TodoQueryDTO;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.TodoService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前账户可见通知（含四态、邮件渠道、失败跟进）、联系邮箱设置、关键待办和待办处理标记。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class NoticeController {

    @Resource
    private ObjectProvider<NoticeService> noticeService;

    @Resource
    private ObjectProvider<TodoService> todoService;

    @GetMapping("/me/notifications")
    public Result<NoticeViews.NotificationListVO> notifications(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid NotificationQueryDTO query) {
        return Result.success(notice().list(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/me/notifications/{notificationRef}/read")
    public ResponseEntity<Result<NoticeViews.Notification>> markNotificationRead(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^notif_[0-9a-f]{32}$") String notificationRef) {
        return ResponseEntity.ok(Result.success(notice().markRead(
                SecurityPrincipalSupport.require(principal), notificationRef)));
    }

    @PostMapping("/me/notifications/{notificationRef}/confirm")
    public ResponseEntity<Result<NoticeViews.Notification>> confirmNotification(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^notif_[0-9a-f]{32}$") String notificationRef,
            @Valid @RequestBody(required = false) NoticeRequests.Confirm request) {
        return ResponseEntity.ok(Result.success(notice().confirm(
                SecurityPrincipalSupport.require(principal), notificationRef, request)));
    }

    @GetMapping("/me/contact-settings")
    public Result<NoticeViews.ContactSettings> contactSettings(
            @AuthenticationPrincipal SecurityPrincipal principal) {
        return Result.success(notice().getContactSettings(SecurityPrincipalSupport.require(principal)));
    }

    @PostMapping("/me/contact-settings")
    public ResponseEntity<Result<NoticeViews.ContactSettings>> updateContactSettings(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid @RequestBody NoticeRequests.ContactSettings request) {
        return ResponseEntity.ok(Result.success(notice().updateContactSettings(
                SecurityPrincipalSupport.require(principal), request)));
    }

    @GetMapping("/notifications/followups")
    public Result<NoticeViews.NotificationListVO> followups(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid NotificationQueryDTO query) {
        return Result.success(notice().listFollowups(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/notifications/{notificationRef}/retry-email")
    public ResponseEntity<Result<NoticeViews.Notification>> retryEmail(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^notif_[0-9a-f]{32}$") String notificationRef) {
        return ResponseEntity.ok(Result.success(notice().retryEmail(
                SecurityPrincipalSupport.require(principal), notificationRef)));
    }

    @PostMapping("/notifications/{notificationRef}/followup")
    public ResponseEntity<Result<NoticeViews.Notification>> recordFollowup(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^notif_[0-9a-f]{32}$") String notificationRef,
            @Valid @RequestBody NoticeRequests.Followup request) {
        return ResponseEntity.ok(Result.success(notice().recordFollowup(
                SecurityPrincipalSupport.require(principal), notificationRef, request)));
    }

    @GetMapping("/me/todos")
    public Result<NoticeViews.TodoListVO> todos(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid TodoQueryDTO query) {
        return Result.success(todo().list(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/todos/{todoRef}/acknowledge")
    public ResponseEntity<Result<NoticeViews.TodoItem>> acknowledge(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^todo_[0-9a-f]{32}$") String todoRef,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ResponseEntity.ok(Result.success(todo().acknowledge(
                SecurityPrincipalSupport.require(principal), todoRef, request.expectedVersion())));
    }

    private NoticeService notice() {
        NoticeService service = noticeService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }

    private TodoService todo() {
        TodoService service = todoService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
