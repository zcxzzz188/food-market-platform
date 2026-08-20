package com.zcx.mapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 在无数据库条件下解析 Slice 1 新增 MyBatis XML，防止资源级映射错误进入集成环境。 */
class Slice1MapperXmlContractTest {

    private static final List<String> RESOURCES = List.of(
            "mapper/organization/OrganizerCertificationCurrentMapper.xml",
            "mapper/organization/OrganizerCertificationCaseMapper.xml",
            "mapper/organization/OrganizerCertificationMaterialMapper.xml",
            "mapper/organization/OrganizerCertificationHistoryMapper.xml",
            "mapper/market/MarketApplicationPolicyMapper.xml",
            "mapper/market/MarketLifecycleHistoryMapper.xml",
            "mapper/market/MarketPublicationHistoryMapper.xml",
            "mapper/market/FoodMarketMapper.xml");

    @Test
    void parsesAllSlice1MapperResources() {
        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        for (String resource : RESOURCES) {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(input, resource);
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            } catch (IOException exception) {
                throw new IllegalStateException("无法读取 " + resource, exception);
            }
        }
    }
}
