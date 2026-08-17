package com.zcx.controller.notice;

import com.zcx.common.api.ApiResponse;
import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.common.ExpectedVersionRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.TodoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 当前账户可见通知、关键待办和待办处理标记。 */
@RestController
@RequestMapping("/api/v1")
public class NoticeController {

    private final ObjectProvider<NoticeService> noticeService;
    private final ObjectProvider<TodoService> todoService;

    public NoticeController(ObjectProvider<NoticeService> noticeService, ObjectProvider<TodoService> todoService) {
        this.noticeService = noticeService;
        this.todoService = todoService;
    }

    @GetMapping("/me/notifications")
    public PageResponse<NoticeViews.Notification> notifications(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size,
            @RequestParam(required = false) Boolean unread) {
        return notice().list(SecurityPrincipalSupport.require(principal), after, size, unread);
    }

    @GetMapping("/me/todos")
    public PageResponse<NoticeViews.TodoItem> todos(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size,
            @RequestParam(required = false) String state) {
        return todo().list(SecurityPrincipalSupport.require(principal), after, size, state);
    }

    @PostMapping("/todos/{todoRef}/acknowledge")
    public ResponseEntity<ApiResponse<NoticeViews.TodoItem>> acknowledge(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^todo_[0-9a-f]{32}$") String todoRef,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ResponseEntity.ok(ApiResponse.of(todo().acknowledge(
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
