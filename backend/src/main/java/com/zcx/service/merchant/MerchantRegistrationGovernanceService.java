package com.zcx.service.merchant;

import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** 平台管理员内部注册治理用例；不暴露为商户公共 HTTP 接口。 */
public interface MerchantRegistrationGovernanceService {

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markDuplicateIdentity(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markOwnershipDisputed(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> requireMerchantTypeReview(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> completeRegistration(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markNotEstablished(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey);
}
