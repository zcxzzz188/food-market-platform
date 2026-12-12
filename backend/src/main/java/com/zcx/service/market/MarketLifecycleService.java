package com.zcx.service.market;

import com.zcx.domain.dto.market.CreateMarketRequest;
import com.zcx.domain.dto.market.MarketQueryDTO;
import com.zcx.domain.dto.market.MarketHistoryQueryDTO;
import com.zcx.domain.dto.market.MarketCommandRequest;
import com.zcx.domain.dto.market.MarketPublicationRequest;
import com.zcx.domain.dto.market.PublicMarketQueryDTO;
import com.zcx.domain.dto.market.UpdateMarketRequest;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** Slice 1 市集配置、人工生命周期命令和公开投影边界。 */
public interface MarketLifecycleService {

    MarketViews.MarketListVO list(SecurityPrincipal principal, MarketQueryDTO query);

    MarketViews.Market get(SecurityPrincipal principal, String marketRef);

    MarketViews.LifecycleHistoryListVO lifecycleHistory(SecurityPrincipal principal, String marketRef,
                                                        MarketHistoryQueryDTO query);

    MarketViews.PublicationHistoryListVO publicationHistory(SecurityPrincipal principal, String marketRef,
                                                            MarketHistoryQueryDTO query);

    ServiceResult<MarketViews.Market> create(SecurityPrincipal principal,
                                              CreateMarketRequest request,
                                              String idempotencyKey);

    ServiceResult<MarketViews.Market> update(SecurityPrincipal principal,
                                              String marketRef,
                                              UpdateMarketRequest request,
                                              String idempotencyKey);

    ServiceResult<MarketViews.Market> command(SecurityPrincipal principal,
                                               String marketRef,
                                               String command,
                                               MarketCommandRequest request,
                                               String idempotencyKey);

    ServiceResult<MarketViews.Market> publication(SecurityPrincipal principal,
                                                   String marketRef,
                                                   MarketPublicationRequest request,
                                                   String idempotencyKey);

    MarketViews.PublicMarketListVO publicList(PublicMarketQueryDTO query);

    MarketViews.PublicMarket publicGet(String marketRef);
}
