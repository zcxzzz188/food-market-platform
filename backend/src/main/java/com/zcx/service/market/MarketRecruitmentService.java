package com.zcx.service.market;

import com.zcx.domain.dto.market.RecruitmentMarketQueryDTO;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** P-03 招商招摊报名衔接服务（在招市集大厅、定向受邀落地页、邀请链接生成）。 */
public interface MarketRecruitmentService {

    MarketViews.RecruitmentMarketListVO listRecruitingMarkets(SecurityPrincipal principal,
                                                              RecruitmentMarketQueryDTO query);

    MarketViews.RecruitmentMarket getByInviteToken(SecurityPrincipal principal, String inviteToken);

    ServiceResult<MarketViews.Market> regenerateInviteLink(SecurityPrincipal principal,
                                                           String marketRef,
                                                           String idempotencyKey);
}
