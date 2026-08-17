package com.zcx.service.audit;

/** 关键业务事务内的追加审计事实写入边界。 */
public interface RequiredAuditService {

    void record(AuditEvent event);
}
