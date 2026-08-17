package com.zcx.domain.entity.identity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdentitySchemaContractTest {

    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1__create_identity_account_role_foundation.sql");

    @Test
    void seedsOnlyTheFiveApprovedBusinessRoles() throws IOException {
        String sql = Files.readString(MIGRATION);
        List<String> expectedRoleCodes = List.of(
                "PLATFORM_ADMIN",
                "PLATFORM_CERT_REVIEWER",
                "ORGANIZER_ADMIN",
                "ORGANIZER_STAFF",
                "FOOD_MERCHANT");

        assertEquals(5, expectedRoleCodes.stream().filter(sql::contains).count());
        assertEquals(5, sql.lines().filter(line -> line.strip().startsWith("(" + "'" )).count());
        assertFalse(sql.contains("GUEST"));
        assertFalse(sql.contains("TENANT"));
        assertFalse(sql.contains("ACTIVITY_REVIEWER"));
    }

    @Test
    void keepsAccountAndRoleBoundariesMinimal() throws IOException, NoSuchFieldException {
        String sql = Files.readString(MIGRATION);

        assertTrue(sql.contains("CREATE TABLE user_account"));
        assertTrue(sql.contains("CREATE TABLE business_role"));
        assertTrue(sql.contains("CREATE TABLE account_role"));
        assertTrue(sql.contains("account_id BIGINT NOT NULL AUTO_INCREMENT"));
        assertTrue(sql.contains("role_id BIGINT NOT NULL AUTO_INCREMENT"));
        assertTrue(sql.contains("account_role_id BIGINT NOT NULL AUTO_INCREMENT"));
        assertTrue(sql.contains("UNIQUE KEY uq_user_account_login_identifier"));
        assertTrue(sql.contains("COLLATE utf8mb4_bin"));
        assertTrue(sql.contains("FOREIGN KEY (account_id) REFERENCES user_account"));
        assertTrue(sql.contains("FOREIGN KEY (role_id) REFERENCES business_role"));
        assertTrue(sql.contains("effective_at DATETIME(6) NOT NULL"));
        assertTrue(sql.contains("revoked_at DATETIME(6) NULL"));
        assertFalse(sql.contains("organizer_id"));
        assertFalse(sql.contains("market_id"));
        assertFalse(sql.contains("tenant_id"));
    }

    @Test
    void usesDefaultNamingWithOnlyVerifiedMappingDifferences() throws NoSuchFieldException {
        assertDefaultTableAndIdMapping(UserAccount.class, "account_id");
        assertDefaultTableAndIdMapping(BusinessRole.class, "role_id");
        assertDefaultTableAndIdMapping(AccountRole.class, "account_role_id");

        assertFalse(UserAccount.class.getDeclaredField("loginIdentifier")
                .isAnnotationPresent(TableField.class));
        assertFalse(BusinessRole.class.getDeclaredField("roleCode")
                .isAnnotationPresent(TableField.class));
        assertFalse(BusinessRole.class.getDeclaredField("roleName")
                .isAnnotationPresent(TableField.class));
        TableField effective = BusinessRole.class.getDeclaredField("effective")
                .getAnnotation(TableField.class);
        assertEquals("is_effective", effective.value());
        assertFalse(AccountRole.class.getDeclaredField("accountId")
                .isAnnotationPresent(TableField.class));
        assertFalse(AccountRole.class.getDeclaredField("roleId")
                .isAnnotationPresent(TableField.class));
    }

    @Test
    void excludesProhibitedDataFields() throws IOException {
        String sql = Files.readString(MIGRATION).toLowerCase();
        List<String> prohibited = List.of(
                "biometric", "face", "fingerprint", "voiceprint", "social_account",
                "contacts", "continuous_location", "location_trace", "unrelated_image");

        assertTrue(prohibited.stream().noneMatch(sql::contains));
        assertTrue(prohibited.stream().noneMatch(this::isEntityFieldName));
    }

    private boolean isEntityFieldName(String prohibited) {
        return List.of(UserAccount.class, BusinessRole.class, AccountRole.class).stream()
                .flatMap(entity -> List.of(entity.getDeclaredFields()).stream())
                .map(field -> field.getName().toLowerCase())
                .anyMatch(fieldName -> fieldName.contains(prohibited));
    }

    private void assertDefaultTableAndIdMapping(Class<?> type, String idColumn)
            throws NoSuchFieldException {
        assertFalse(type.isAnnotationPresent(TableName.class));
        TableId tableId = type.getDeclaredField("id").getAnnotation(TableId.class);
        assertEquals(idColumn, tableId.value());
        assertEquals(IdType.NONE, tableId.type());
    }
}
