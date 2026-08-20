package com.zcx.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 分页废止参数、数值边界和请求关联头的 HTTP 合同门禁。 */
@SpringBootTest(properties = "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")
@AutoConfigureMockMvc
class PaginationHttpContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void rejectsLegacyCursorParameterWithUnifiedErrorAndRequestIdHeader() throws Exception {
        mockMvc.perform(get("/api/v1/public/markets").param("page[after]", "legacy"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value(400002))
                .andExpect(jsonPath("$.msg").isString())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.requestId").doesNotExist());
    }

    @Test
    void rejectsPageSizeAboveOneHundred() throws Exception {
        mockMvc.perform(get("/api/v1/public/markets").param("pageSize", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value(400001))
                .andExpect(jsonPath("$.data").isEmpty());
    }
}
