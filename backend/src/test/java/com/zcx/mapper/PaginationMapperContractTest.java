package com.zcx.mapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** PageHelper 分页必须由 Service 启动，列表 SQL 不再自行拼接游标或 LIMIT。 */
class PaginationMapperContractTest {

    private static final List<String> MAPPERS = List.of(
            "audit/AuditLogMapper.xml", "market/FoodMarketMapper.xml", "notice/NotificationMapper.xml",
            "notice/TodoItemMapper.xml", "organization/OrganizerCertificationCurrentMapper.xml",
            "organization/OrganizerCertificationHistoryMapper.xml", "organization/OrganizerMemberMapper.xml");

    @Test
    void paginationMappersDoNotOwnCursorOrDynamicLimit() throws IOException {
        for (String mapper : MAPPERS) {
            String xml = Files.readString(Path.of("src/main/resources/mapper").resolve(mapper));
            assertFalse(xml.contains("afterId"), mapper);
            assertFalse(xml.contains("LIMIT #{limit}"), mapper);
        }
    }

    @Test
    void allPagedServicesStartPageHelper() throws IOException {
        List<String> services = List.of(
                "audit/impl/AuditHistoryServiceImpl.java", "market/impl/MarketLifecycleServiceImpl.java",
                "notice/impl/NoticeServiceImpl.java", "notice/impl/TodoServiceImpl.java",
                "organization/impl/OrganizerCertificationServiceImpl.java",
                "organization/impl/OrganizerMemberServiceImpl.java");
        for (String service : services) {
            String source = Files.readString(Path.of("src/main/java/com/zcx/service").resolve(service));
            assertTrue(source.contains("PageHelper.startPage("), service);
            assertFalse(source.contains("CursorCodec"), service);
            assertFalse(source.contains("PageResponse"), service);
        }
    }
}
