package com.zcx.service.notice.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.config.NotificationMailProperties;
import com.zcx.domain.dto.notice.NoticeRequests;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.notice.NotificationChannelDelivery;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.notice.NotificationMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ScopeGuard;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.EmailChannelClient;
import com.zcx.service.notice.NoticeService;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** P-05 回归测试：站内/邮件双通道真实 SMTP 交互、四态区分（已发送/送达/已读/已确认）与失败责任人跟进。 */
class NoticeReachAndMailChannelTest {

    private static final String NOTIF_REF = "notif_abcdef0123456789abcdef0123456789";

    @Test
    void smtpClientDeliversToRealTcpServerAndDistinguishesSentFromReadOrConfirmed() throws Exception {
        AtomicReference<String> receivedData = new AtomicReference<>("");
        try (ServerSocket server = new ServerSocket(0)) {
            ExecutorService pool = Executors.newSingleThreadExecutor();
            pool.submit(() -> {
                try (Socket client = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                     BufferedWriter out = new BufferedWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))) {
                    out.write("220 local-test-smtp ready\r\n");
                    out.flush();
                    StringBuilder transcript = new StringBuilder();
                    boolean inData = false;
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (inData) {
                            if (".".equals(line)) {
                                inData = false;
                                out.write("250 2.0.0 queued as test-1\r\n");
                                out.flush();
                            } else {
                                transcript.append(line).append("\n");
                            }
                            continue;
                        }
                        if (line.startsWith("EHLO")) {
                            out.write("250-local-test-smtp\r\n250 OK\r\n");
                        } else if (line.startsWith("MAIL FROM:") || line.startsWith("RCPT TO:")) {
                            out.write("250 OK\r\n");
                        } else if (line.equals("DATA")) {
                            inData = true;
                            out.write("354 End data with <CR><LF>.<CR><LF>\r\n");
                        } else if (line.equals("QUIT")) {
                            out.write("221 Bye\r\n");
                            out.flush();
                            break;
                        }
                        out.flush();
                    }
                    receivedData.set(transcript.toString());
                } catch (Exception ignored) {
                }
            });

            NotificationMailProperties props = new NotificationMailProperties();
            props.setEnabled(true);
            props.setHost("127.0.0.1");
            props.setPort(server.getLocalPort());
            props.setFrom("noreply@foodmarket.local");
            SmtpEmailChannelClient client = new SmtpEmailChannelClient(props);

            EmailChannelClient.EmailDeliveryResult res = client.send(new EmailChannelClient.EmailMessage(
                    NOTIF_REF, "merchant@example.com", "收到现场整改通知", "请于 1 小时内清理操作台",
                    "http://127.0.0.1:5173/#/onsite-participations/ons_1", LocalDateTime.of(2026, 12, 20, 12, 0)));

            pool.shutdownNow();
            assertTrue(res.succeeded());
            assertEquals("SENT", res.statusCode());
            assertTrue(res.providerResponse().contains("不代表收件人已阅读或已行动"));
            assertTrue(receivedData.get().contains("To: <merchant@example.com>"));
            assertTrue(receivedData.get().contains("Subject: =?UTF-8?B?"));
        }
    }

    @Test
    void smtpClientReturnsFailedWhenMissingEmailOrUnconfiguredOrRejected() throws Exception {
        NotificationMailProperties unconfigured = new NotificationMailProperties();
        SmtpEmailChannelClient client = new SmtpEmailChannelClient(unconfigured);

        EmailChannelClient.EmailDeliveryResult missing = client.send(new EmailChannelClient.EmailMessage(
                NOTIF_REF, "", "标题", "内容", null, null));
        assertFalse(missing.succeeded());
        assertEquals("FAILED", missing.statusCode());
        assertEquals("RECIPIENT_EMAIL_MISSING", missing.failureCode());

        EmailChannelClient.EmailDeliveryResult noHost = client.send(new EmailChannelClient.EmailMessage(
                NOTIF_REF, "merchant@example.com", "标题", "内容", null, null));
        assertFalse(noHost.succeeded());
        assertEquals("SMTP_NOT_CONFIGURED", noHost.failureCode());

        try (ServerSocket rejectServer = new ServerSocket(0)) {
            ExecutorService pool = Executors.newSingleThreadExecutor();
            pool.submit(() -> {
                try (Socket clientSock = rejectServer.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(clientSock.getInputStream(), StandardCharsets.UTF_8));
                     BufferedWriter out = new BufferedWriter(new OutputStreamWriter(clientSock.getOutputStream(), StandardCharsets.UTF_8))) {
                    out.write("220 reject-smtp\r\n");
                    out.flush();
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (line.startsWith("EHLO") || line.startsWith("MAIL FROM:")) {
                            out.write("250 OK\r\n");
                        } else if (line.startsWith("RCPT TO:")) {
                            out.write("550 5.1.1 User unknown\r\n");
                            out.flush();
                            break;
                        }
                        out.flush();
                    }
                } catch (Exception ignored) {
                }
            });
            NotificationMailProperties rejectProps = new NotificationMailProperties();
            rejectProps.setHost("127.0.0.1");
            rejectProps.setPort(rejectServer.getLocalPort());
            SmtpEmailChannelClient rejectClient = new SmtpEmailChannelClient(rejectProps);
            EmailChannelClient.EmailDeliveryResult rejected = rejectClient.send(new EmailChannelClient.EmailMessage(
                    NOTIF_REF, "missing@example.com", "标题", "内容", null, null));
            pool.shutdownNow();
            assertEquals("FAILED", rejected.statusCode());
            assertEquals("SMTP_REJECTED", rejected.failureCode());
        }
    }

    @Test
    void notificationFlowsThroughFourStatesAndFailedEmailTriggersResponsibleFollowup() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        UserAccountMapper accountMapper = mock(UserAccountMapper.class);
        EmailChannelClient emailClient = mock(EmailChannelClient.class);
        RequiredAuditService auditService = mock(RequiredAuditService.class);
        NotificationMailProperties mailProps = new NotificationMailProperties();

        NoticeServiceImpl service = new NoticeServiceImpl(
                mapper, scopeGuard, new ExternalRefGenerator(), accountMapper, emailClient, mailProps, auditService);

        UserAccount merchant = new UserAccount();
        merchant.setId(40L);
        merchant.setAccountRef("acct_40404040404040404040404040404040");
        merchant.setEmailNotificationEnabled(true);
        merchant.setContactEmail(null);
        when(accountMapper.selectContactById(40L)).thenReturn(merchant);
        when(mapper.insert(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(901L);
            return 1;
        });
        when(emailClient.send(any())).thenReturn(new EmailChannelClient.EmailDeliveryResult(
                "FAILED", null, "RECIPIENT_EMAIL_MISSING", "未绑定邮箱", LocalDateTime.now(ZoneOffset.UTC), null));
        var boundary=mock(com.zcx.mapper.identity.RevocationCascadeMapper.class);
        when(boundary.serializeAccessChanges()).thenReturn(1L);
        when(boundary.lockMarket(2L)).thenReturn(2L); when(boundary.lockOrganizer(1L)).thenReturn(1L);
        when(mapper.responsibilityScope(any(),any(),any(),any())).thenReturn(
                new com.zcx.domain.query.notice.NotificationResponsibilityScope(1L,2L,40L));
        when(mapper.validResponsibilityOwner(eq(20L),eq(1L),eq(2L),any(),eq(40L),eq(40L),any())).thenReturn(true);
        when(mapper.insertChannelDelivery(any())).thenReturn(1);
        when(mapper.markFollowupPending(eq(901L),any())).thenReturn(1);
        AtomicReference<Notification> stored=new AtomicReference<>();
        when(mapper.insert(any(Notification.class))).thenAnswer(inv->{
            Notification n=inv.getArgument(0); n.setId(901L); stored.set(n); return 1;
        });
        when(mapper.selectDelivery(anyString(),anyBoolean())).thenAnswer(inv->stored.get());
        org.springframework.test.util.ReflectionTestUtils.setField(service,"delivery",
                new NotificationDeliveryService(mapper,boundary,accountMapper,auditService,new ExternalRefGenerator(),scopeGuard));

        // 1. 创建通知：站内 DELIVERED，邮件 FAILED -> 自动转入责任人跟进 PENDING
        service.createPostCommitNotification(new NoticeService.NotificationCommand(
                40L, null, null, "ONSITE:rect_1:TODO:0", "ONSITE_RECTIFICATION_ISSUED",
                "收到现场整改通知", "请在 1 小时内完成整改并拍照回传", 20L,
                "/onsite-participations/ons_1", LocalDateTime.now(ZoneOffset.UTC).plusMinutes(45), 20L));

        ArgumentCaptor<NotificationChannelDelivery> deliveryCaptor = ArgumentCaptor.forClass(NotificationChannelDelivery.class);
        verify(mapper, times(2)).insertChannelDelivery(deliveryCaptor.capture());
        assertEquals("IN_APP", deliveryCaptor.getAllValues().get(0).getChannelCode());
        assertEquals("DELIVERED", deliveryCaptor.getAllValues().get(0).getStatusCode());
        assertEquals("EMAIL", deliveryCaptor.getAllValues().get(1).getChannelCode());
        assertEquals("FAILED", deliveryCaptor.getAllValues().get(1).getStatusCode());
        verify(mapper).markFollowupPending(eq(901L), any(LocalDateTime.class));

        // 2. 商户显式确认通知 -> CONFIRMED
        SecurityPrincipal merchantPrincipal = new SecurityPrincipal(40L, merchant.getAccountRef(), "fam_m");
        when(scopeGuard.resolveRole(40L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        Notification locked = new Notification();
        locked.setId(901L);
        locked.setNotificationRef(NOTIF_REF);
        locked.setRecipientAccountId(40L);
        locked.setVersion(1L);
        when(mapper.selectByRefAndAccountForUpdate(eq(NOTIF_REF), eq(40L), isNull(), eq(false), eq(false), any())).thenReturn(locked);
        when(mapper.markConfirmed(eq(901L), eq(40L), eq(1L), any(), eq("已看到，正在拍照整改"), any())).thenReturn(1);
        NotificationRecord confirmedRec = new NotificationRecord();
        confirmedRec.setId(901L);
        confirmedRec.setNotificationRef(NOTIF_REF);
        confirmedRec.setNotificationTypeCode("ONSITE_RECTIFICATION_ISSUED");
        confirmedRec.setTitle("收到现场整改通知");
        confirmedRec.setReachStateCode("CONFIRMED");
        confirmedRec.setSentAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(2));
        confirmedRec.setDeliveredAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(2));
        confirmedRec.setReadAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        confirmedRec.setConfirmedAt(LocalDateTime.now(ZoneOffset.UTC));
        confirmedRec.setConfirmNote("已看到，正在拍照整改");
        confirmedRec.setFollowupStatusCode("PENDING");
        confirmedRec.setActionPath("/onsite-participations/ons_1");
        when(mapper.selectViewByRefAndAccount(eq(NOTIF_REF), eq(40L), isNull(), eq(false), eq(false), any())).thenReturn(confirmedRec);
        when(mapper.selectChannelDeliveriesByNotificationIds(List.of(901L))).thenReturn(deliveryCaptor.getAllValues());

        NoticeViews.Notification confirmed = service.confirm(merchantPrincipal, NOTIF_REF, new NoticeRequests.Confirm("已看到，正在拍照整改"));
        assertEquals("CONFIRMED", confirmed.reachStateCode());
        assertNotNull(confirmed.sentAt());
        assertNotNull(confirmed.deliveredAt());
        assertNotNull(confirmed.readAt());
        assertNotNull(confirmed.confirmedAt());
        assertEquals("已看到，正在拍照整改", confirmed.confirmNote());
        assertTrue(confirmed.taskCardText().contains("收到现场整改通知"));

        // 3. 商户不得越权访问责任人跟进队列
        BusinessException merchantDenied = assertThrows(BusinessException.class,
                () -> service.listFollowups(merchantPrincipal, new NotificationQueryDTO()));
        assertEquals("FORBIDDEN", merchantDenied.getErrorCode().name());

        // 4. 工作人员作为责任人登记人工联系跟进 -> RESOLVED
        SecurityPrincipal staffPrincipal = new SecurityPrincipal(20L, "acct_20202020202020202020202020202020", "fam_s");
        OrganizerMemberRecord staffMember = new OrganizerMemberRecord();
        staffMember.setOrganizerId(77L);
        when(scopeGuard.resolveRole(20L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_STAFF, List.of(), List.of(staffMember)));
        locked.setFollowupStatusCode("PENDING");
        when(mapper.selectFollowupByRefForUpdate(eq(NOTIF_REF), eq(20L), eq(77L), eq(false), eq(false), eq(false), any())).thenReturn(locked);
        when(mapper.resolveFollowup(eq(901L), eq(1L), eq("MANUAL_CONTACT"), eq("已电话联系摊主并现场转发任务卡"), eq(20L), any(), any())).thenReturn(1);
        confirmedRec.setFollowupStatusCode("RESOLVED");
        confirmedRec.setFollowupChannelCode("MANUAL_CONTACT");
        confirmedRec.setFollowupNote("已电话联系摊主并现场转发任务卡");
        when(mapper.selectFollowupViewByRef(eq(NOTIF_REF), eq(20L), eq(77L), eq(false), eq(false), eq(false), any())).thenReturn(confirmedRec);

        NoticeViews.Notification resolved = service.recordFollowup(
                staffPrincipal, NOTIF_REF, new NoticeRequests.Followup("MANUAL_CONTACT", "已电话联系摊主并现场转发任务卡"));
        assertEquals("RESOLVED", resolved.followupStatusCode());
        assertEquals("MANUAL_CONTACT", resolved.followupChannelCode());
    }

    @Test
    void platformReviewerCannotAccessOrganizerPrivateFollowupsWhileResponsibleOwnerStillCan() throws Exception {
        NotificationMapper mapper = mock(NotificationMapper.class);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        UserAccountMapper accountMapper = mock(UserAccountMapper.class);
        EmailChannelClient emailClient = mock(EmailChannelClient.class);
        RequiredAuditService auditService = mock(RequiredAuditService.class);
        NotificationMailProperties mailProps = new NotificationMailProperties();

        NoticeServiceImpl service = new NoticeServiceImpl(
                mapper, scopeGuard, new ExternalRefGenerator(), accountMapper, emailClient, mailProps, auditService);

        SecurityPrincipal reviewer = new SecurityPrincipal(50L, "acct_50505050505050505050505050505050", "fam_r");
        when(scopeGuard.resolveRole(50L)).thenReturn(
                new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_CERT_REVIEWER, List.of(), List.of()));
        when(mapper.listFollowups(eq(50L), isNull(), eq(false), eq(true), eq(false), isNull(), any()))
                .thenReturn(List.of());
        when(mapper.selectFollowupByRefForUpdate(eq(NOTIF_REF), eq(50L), isNull(), eq(false), eq(true), eq(false), any()))
                .thenReturn(null);
        var boundary = mock(com.zcx.mapper.identity.RevocationCascadeMapper.class);
        when(boundary.serializeAccessChanges()).thenReturn(1L);
        when(boundary.lockMarket(2L)).thenReturn(2L);
        when(boundary.lockOrganizer(77L)).thenReturn(77L);
        Notification privateNotice = new Notification();
        privateNotice.setNotificationRef(NOTIF_REF);
        privateNotice.setOrganizerId(77L);
        privateNotice.setMarketId(2L);
        privateNotice.setOwnerAccountId(20L);
        when(mapper.selectDelivery(eq(NOTIF_REF), anyBoolean())).thenReturn(privateNotice);
        when(mapper.responsibilityScope(eq(77L), eq(2L), isNull(), isNull())).thenReturn(
                new com.zcx.domain.query.notice.NotificationResponsibilityScope(77L, 2L, 40L));
        when(mapper.validResponsibilityOwner(eq(20L), eq(77L), eq(2L), isNull(), eq(40L), isNull(), any())).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "delivery",
                new NotificationDeliveryService(mapper, boundary, accountMapper, auditService, new ExternalRefGenerator(), scopeGuard));

        // 1. 非责任平台审核员读取跟进列表只按其有限角色位过滤，看不到组织私有通知
        NoticeViews.NotificationListVO reviewerList = service.listFollowups(reviewer, new NotificationQueryDTO());
        assertEquals(0, reviewerList.records().size());
        verify(mapper).listFollowups(eq(50L), isNull(), eq(false), eq(true), eq(false), isNull(), any());

        // 2. 非责任平台审核员尝试重发或登记跟进组织私有通知 -> 中性 404 拒绝且不触碰写操作
        BusinessException retryDenied = assertThrows(BusinessException.class,
                () -> service.retryEmail(reviewer, NOTIF_REF));
        assertEquals("FORBIDDEN_OR_NOT_FOUND", retryDenied.getErrorCode().name());
        BusinessException followupDenied = assertThrows(BusinessException.class,
                () -> service.recordFollowup(reviewer, NOTIF_REF, new NoticeRequests.Followup("MANUAL_CONTACT", "越权尝试")));
        assertEquals("FORBIDDEN_OR_NOT_FOUND", followupDenied.getErrorCode().name());
        verify(mapper, never()).resolveFollowup(anyLong(), anyLong(), anyString(), anyString(), anyLong(), any(), any());
        verify(emailClient, never()).send(any());

        // 3. 平台管理员与平台审核员角色位独立传递，不共享无条件放行标记
        SecurityPrincipal platformAdmin = new SecurityPrincipal(1L, "acct_01010101010101010101010101010101", "fam_a");
        when(scopeGuard.resolveRole(1L)).thenReturn(
                new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(mapper.listFollowups(eq(1L), isNull(), eq(true), eq(false), eq(false), isNull(), any()))
                .thenReturn(List.of());
        assertEquals(0, service.listFollowups(platformAdmin, new NotificationQueryDTO()).records().size());
        verify(mapper).listFollowups(eq(1L), isNull(), eq(true), eq(false), eq(false), isNull(), any());

        // 4. 同组织管理员在组织范围内合法可见
        SecurityPrincipal orgAdmin = new SecurityPrincipal(21L, "acct_21212121212121212121212121212121", "fam_o");
        OrganizerMemberRecord adminMember = new OrganizerMemberRecord();
        adminMember.setOrganizerId(77L);
        when(scopeGuard.resolveRole(21L)).thenReturn(
                new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of(adminMember)));
        NotificationRecord orgRec = new NotificationRecord();
        orgRec.setId(902L);
        orgRec.setNotificationRef(NOTIF_REF);
        orgRec.setNotificationTypeCode("ACTIVITY_ADMISSION");
        orgRec.setTitle("市集报名已获准");
        orgRec.setFollowupStatusCode("PENDING");
        when(mapper.listFollowups(eq(21L), eq(77L), eq(false), eq(false), eq(true), isNull(), any()))
                .thenReturn(List.of(orgRec));
        NoticeViews.NotificationListVO orgList = service.listFollowups(orgAdmin, new NotificationQueryDTO());
        assertEquals(1, orgList.records().size());

        // 5. 校验 NotificationMapper.xml 的 followupScopeFilter 已彻底移除 platformRole=TRUE 无条件放行
        try (var stream = getClass().getClassLoader().getResourceAsStream("mapper/notice/NotificationMapper.xml")) {
            assertNotNull(stream);
            String xml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int start = xml.indexOf("<sql id=\"followupScopeFilter\">");
            int end = xml.indexOf("</sql>", start);
            assertTrue(start > 0 && end > start);
            String followupSql = xml.substring(start, end);
            assertFalse(followupSql.contains("#{platformRole} = TRUE"));
            assertTrue(followupSql.contains("#{platformReviewer} = TRUE"));
            assertTrue(followupSql.contains("MERCHANT_CERTIFICATION"));
            assertTrue(followupSql.contains("n.owner_account_id = #{actorAccountId}"));
        }
    }
}
