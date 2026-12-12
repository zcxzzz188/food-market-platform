package com.zcx.service.market.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.exception.BusinessException;
import com.zcx.domain.dto.market.MarketHistoryQueryDTO;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketLifecycleHistory;
import com.zcx.domain.entity.market.MarketPublicationHistory;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.mapper.market.MarketLifecycleHistoryMapper;
import com.zcx.mapper.market.MarketPublicationHistoryMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ScopeGuard;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MarketHistoryTest {
    private final SecurityPrincipal principal = new SecurityPrincipal(7L, "acct_test", "fam_test");
    private final ScopeGuard guard = mock(ScopeGuard.class);
    private final MarketLifecycleHistoryMapper lifecycle = mock(MarketLifecycleHistoryMapper.class);
    private final MarketPublicationHistoryMapper publication = mock(MarketPublicationHistoryMapper.class);
    private final MarketLifecycleServiceImpl service = new MarketLifecycleServiceImpl(
            guard, null, null, lifecycle, publication, null, null, null, null, null,
            null, null, null, new ObjectMapper(), null);

    @AfterEach
    void clearPage() {
        PageHelper.clearPage();
    }

    @Test
    void scopesBothHistoryQueriesBeforeReadingAndMapsExternalRefs() {
        FoodMarket market = new FoodMarket();
        market.setLifecycleStatus("CREATED_NOT_OPEN");
        when(guard.requireMarketAdmin(principal, "mkt_test")).thenReturn(
                new ScopeGuard.MarketScope(null, null, market, null, null));
        MarketLifecycleHistory change = new MarketLifecycleHistory();
        change.setHistoryRef("hist_lifecycle");
        change.setMarketRef("mkt_test");
        change.setTransitionCode("MARKET_CREATED");
        MarketPublicationHistory published = new MarketPublicationHistory();
        published.setHistoryRef("hist_publication");
        published.setMarketRef("mkt_test");
        published.setToPublicStatus("PUBLISHED");
        when(lifecycle.listByMarket("mkt_test")).thenReturn(List.of(change));
        when(publication.listByMarket("mkt_test")).thenReturn(List.of(published));
        MarketViews.LifecycleHistoryListVO history = service.lifecycleHistory(principal, "mkt_test", new MarketHistoryQueryDTO());
        assertEquals("hist_lifecycle", history.records().get(0).historyRef());
        assertEquals("MARKET_CREATED", history.records().get(0).transitionCode());
        assertEquals(1L, history.total());
        assertEquals("PUBLISHED", service.publicationHistory(principal, "mkt_test",
                new MarketHistoryQueryDTO()).records().get(0).toPublicStatus());
        InOrder order = inOrder(guard, lifecycle, publication);
        order.verify(guard).requireMarketAdmin(principal, "mkt_test");
        order.verify(lifecycle).listByMarket("mkt_test");
        order.verify(guard).requireMarketAdmin(principal, "mkt_test");
        order.verify(publication).listByMarket("mkt_test");
    }

    @Test
    void outOfScopeNeverReadsHistoryOrItsCount() {
        when(guard.requireMarketAdmin(principal, "mkt_other")).thenThrow(ApiExceptions.notFound());
        assertThrows(BusinessException.class, () -> service.lifecycleHistory(
                principal, "mkt_other", new MarketHistoryQueryDTO()));
        assertThrows(BusinessException.class, () -> service.publicationHistory(
                principal, "mkt_other", new MarketHistoryQueryDTO()));
        verifyNoInteractions(lifecycle, publication);
    }
}
