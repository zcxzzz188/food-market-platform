package com.zcx.domain.entity.identity;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.ToString;

/** Refresh Token 轮换与 Access 会话撤销的 MySQL 事实。 */
@Data
public class AuthRefreshToken {

    /** 数据库内部主键。 */
    @TableId("auth_refresh_token_id")
    private Long id;

    /** Refresh JWT 的 jti。 */
    private String tokenJti;

    /** Access JWT sid 使用的 Token family 外部引用。 */
    private String tokenFamilyRef;

    /** Refresh 原文 SHA-256 十六进制哈希，不是凭据原文。 */
    @ToString.Exclude
    private String tokenHash;

    /** 所属账户内部主键。 */
    private Long accountId;

    /** 签发时间。 */
    private LocalDateTime issuedAt;

    /** family 绝对过期时间。 */
    private LocalDateTime expiresAt;

    /** 撤销时间；为空表示该记录尚未撤销。 */
    private LocalDateTime revokedAt;

    /** 轮换产生的新 Token jti。 */
    private String replacedByTokenJti;

    /** 撤销原因代码。 */
    private String revokeReasonCode;

    /** 轮换/撤销并发版本。 */
    private Long version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
