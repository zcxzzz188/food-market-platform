package com.zcx.service.notice.impl;

import com.zcx.config.NotificationMailProperties;
import com.zcx.service.notice.EmailChannelClient;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.springframework.stereotype.Component;

/**
 * 基于 Java 标准库实现的轻量化 RFC 5321 SMTP 投递器（零新增第三方依赖）。
 * SMTP 250 仅证明邮件服务器已受理投递（记录为 SENT），不代表收件人已查收或已行动。
 */
@Component
public class SmtpEmailChannelClient implements EmailChannelClient {

    private static final Pattern SIMPLE_EMAIL = Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]+$");
    private final NotificationMailProperties properties;

    public SmtpEmailChannelClient(NotificationMailProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isConfigured() {
        return properties != null && properties.isConfigured();
    }

    @Override
    public EmailDeliveryResult send(EmailMessage message) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String to = message == null || message.toEmail() == null ? "" : message.toEmail().trim();
        if (to.isEmpty() || !SIMPLE_EMAIL.matcher(to).matches()) {
            return new EmailDeliveryResult("FAILED", null, "RECIPIENT_EMAIL_MISSING",
                    "收件人尚未绑定有效联系邮箱，邮件未发出，请责任人人工联系或转发任务卡。", now, null);
        }
        if (properties == null || !properties.isEnabled()) {
            return new EmailDeliveryResult("FAILED", null, "EMAIL_CHANNEL_DISABLED",
                    "邮件通道当前已关闭，请责任人人工跟进。", now, null);
        }
        if (!properties.isConfigured()) {
            return new EmailDeliveryResult("FAILED", null, "SMTP_NOT_CONFIGURED",
                    "当前环境未配置外部 SMTP 服务器（APP_MAIL_SMTP_HOST），邮件未发出，请责任人人工联系或转发任务卡。", now, null);
        }

        String from = sanitizeHeader(properties.getFrom() == null || properties.getFrom().isBlank()
                ? "noreply@foodmarket.local" : properties.getFrom().trim());
        String host = properties.getHost().trim();
        int port = properties.getPort();
        String tlsMode = properties.getTlsMode() == null ? "NONE" : properties.getTlsMode().trim().toUpperCase(Locale.ROOT);

        try (Socket rawSocket = openSocket(host, port, tlsMode)) {
            Socket active = rawSocket;
            BufferedReader reader = new BufferedReader(new InputStreamReader(active.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(active.getOutputStream(), StandardCharsets.UTF_8));

            String greeting = readResponse(reader);
            if (!greeting.startsWith("220")) {
                return rejected("SMTP 握手被拒：" + trimResponse(greeting), now);
            }

            String ehlo = sendCommand(reader, writer, "EHLO food-market-platform");
            if (!ehlo.startsWith("250")) {
                return rejected("SMTP EHLO 失败：" + trimResponse(ehlo), now);
            }

            if ("STARTTLS".equals(tlsMode)) {
                String startTls = sendCommand(reader, writer, "STARTTLS");
                if (!startTls.startsWith("220")) {
                    return rejected("SMTP STARTTLS 失败：" + trimResponse(startTls), now);
                }
                SSLSocket sslSocket = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(active, host, port, true);
                sslSocket.setSoTimeout(properties.getReadTimeoutMs());
                sslSocket.startHandshake();
                active = sslSocket;
                reader = new BufferedReader(new InputStreamReader(active.getInputStream(), StandardCharsets.UTF_8));
                writer = new BufferedWriter(new OutputStreamWriter(active.getOutputStream(), StandardCharsets.UTF_8));
                ehlo = sendCommand(reader, writer, "EHLO food-market-platform");
                if (!ehlo.startsWith("250")) {
                    return rejected("STARTTLS 后 EHLO 失败：" + trimResponse(ehlo), now);
                }
            }

            if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
                String authInit = sendCommand(reader, writer, "AUTH LOGIN");
                if (!authInit.startsWith("334")) {
                    return rejected("SMTP AUTH 初始化失败：" + trimResponse(authInit), now);
                }
                String userResp = sendCommand(reader, writer, base64(properties.getUsername()));
                if (!userResp.startsWith("334")) {
                    return rejected("SMTP 用户名校验失败：" + trimResponse(userResp), now);
                }
                String passResp = sendCommand(reader, writer, base64(properties.getPassword() == null ? "" : properties.getPassword()));
                if (!passResp.startsWith("235")) {
                    return rejected("SMTP 认证失败：" + trimResponse(passResp), now);
                }
            }

            String mailFrom = sendCommand(reader, writer, "MAIL FROM:<" + from + ">");
            if (!mailFrom.startsWith("250")) {
                return rejected("SMTP MAIL FROM 失败：" + trimResponse(mailFrom), now);
            }
            String rcptTo = sendCommand(reader, writer, "RCPT TO:<" + sanitizeHeader(to) + ">");
            if (!rcptTo.startsWith("250") && !rcptTo.startsWith("251")) {
                return rejected("SMTP RCPT TO 被拒：" + trimResponse(rcptTo), now);
            }
            String dataInit = sendCommand(reader, writer, "DATA");
            if (!dataInit.startsWith("354")) {
                return rejected("SMTP DATA 阶段失败：" + trimResponse(dataInit), now);
            }

            String encodedSubject = "=?UTF-8?B?" + base64(sanitizeHeader(message.subject())) + "?=";
            String fullBody = buildTextBody(message);
            String encodedBody = Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.US_ASCII))
                    .encodeToString(fullBody.getBytes(StandardCharsets.UTF_8));

            StringBuilder mime = new StringBuilder();
            mime.append("From: <").append(from).append(">\r\n");
            mime.append("To: <").append(sanitizeHeader(to)).append(">\r\n");
            mime.append("Subject: ").append(encodedSubject).append("\r\n");
            mime.append("MIME-Version: 1.0\r\n");
            mime.append("Content-Type: text/plain; charset=UTF-8\r\n");
            mime.append("Content-Transfer-Encoding: base64\r\n");
            mime.append("\r\n");
            mime.append(encodedBody).append("\r\n.\r\n");
            writer.write(mime.toString());
            writer.flush();

            String dataResp = readResponse(reader);
            try {
                writer.write("QUIT\r\n");
                writer.flush();
            } catch (IOException ignored) {
                // QUIT 阶段忽略远端提前关闭连接
            }

            if (!dataResp.startsWith("250")) {
                return rejected("SMTP 正文投递被拒：" + trimResponse(dataResp), now);
            }
            // SMTP 250 表示邮件服务器已受理发送，严格记录为 SENT（邮件服务器受理，不等同于收件人已读或已行动）
            return new EmailDeliveryResult("SENT",
                    "SMTP 服务器已受理（" + trimResponse(dataResp) + "）；不代表收件人已阅读或已行动。",
                    null, null, now, null);
        } catch (IOException exception) {
            return new EmailDeliveryResult("FAILED", null, "SMTP_CONNECT_FAILED",
                    "邮件服务器连接或通信失败（" + exception.getClass().getSimpleName() + "），已转责任人跟进。", now, null);
        }
    }

    private Socket openSocket(String host, int port, String tlsMode) throws IOException {
        if ("SSL".equals(tlsMode)) {
            Socket ssl = SSLSocketFactory.getDefault().createSocket();
            ssl.connect(new InetSocketAddress(host, port), properties.getConnectTimeoutMs());
            ssl.setSoTimeout(properties.getReadTimeoutMs());
            return ssl;
        }
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), properties.getConnectTimeoutMs());
        socket.setSoTimeout(properties.getReadTimeoutMs());
        return socket;
    }

    private String sendCommand(BufferedReader reader, BufferedWriter writer, String command) throws IOException {
        writer.write(command + "\r\n");
        writer.flush();
        return readResponse(reader);
    }

    private String readResponse(BufferedReader reader) throws IOException {
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            if (!response.isEmpty()) {
                response.append(" | ");
            }
            response.append(line);
            if (line.length() < 4 || line.charAt(3) != '-') {
                break;
            }
        }
        return response.toString();
    }

    private String buildTextBody(EmailMessage message) {
        StringBuilder sb = new StringBuilder();
        sb.append(message.subject() == null ? "浙江美食市集平台通知" : message.subject()).append("\n\n");
        if (message.body() != null && !message.body().isBlank()) {
            sb.append(message.body()).append("\n\n");
        }
        if (message.dueAt() != null) {
            sb.append("截止时间（UTC）：").append(message.dueAt()).append("\n");
        }
        if (message.actionUrl() != null && !message.actionUrl().isBlank()) {
            sb.append("手机/网页直达链接：").append(message.actionUrl()).append("\n");
        }
        sb.append("通知编号：").append(message.notificationRef()).append("\n");
        sb.append("提示：请登录平台查看详情并点击“已确认”以便责任人知悉。");
        return sb.toString();
    }

    private EmailDeliveryResult rejected(String reason, LocalDateTime now) {
        return new EmailDeliveryResult("FAILED", null, "SMTP_REJECTED", trimResponse(reason), now, null);
    }

    private String sanitizeHeader(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String trimResponse(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 300 ? value : value.substring(0, 300);
    }
}
