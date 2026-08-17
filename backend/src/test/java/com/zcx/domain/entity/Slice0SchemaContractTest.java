package com.zcx.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.identity.AuthRefreshToken;
import com.zcx.domain.entity.market.ActivityReviewerAssignment;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketAuthorization;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerMember;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 0 物理表、外部引用和当前唯一性合同的静态门禁。 */
class Slice0SchemaContractTest {

    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V2__create_slice0_scope_notice_audit.sql");

    @Test
    void createsOnlyTheApprovedSlice0Tables() throws IOException {
        String sql = Files.readString(MIGRATION);
        List<String> tables = List.of(
                "organizer", "food_market", "auth_refresh_token", "organizer_member",
                "market_authorization", "activity_reviewer_assignment", "notification", "todo_item", "audit_log");
        assertEquals(9, tables.stream().filter(table -> sql.contains("CREATE TABLE " + table)).count());
        assertFalse(sql.contains("CREATE TABLE tenant"));
        assertFalse(sql.toLowerCase().contains("tenant_id"));
        assertFalse(sql.contains("member_scope_code"));
    }

    @Test
    void enforcesExternalReferencesAndCurrentUniqueFacts() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL"));
        assertTrue(sql.contains("CHECK (account_ref REGEXP '^acct_[0-9a-f]{32}$') ENFORCED"));
        assertTrue(sql.contains("GENERATED ALWAYS AS"));
        assertTrue(sql.contains("uq_member_current"));
        assertTrue(sql.contains("uq_market_auth_current"));
        assertTrue(sql.contains("uq_assignment_current"));
        assertTrue(sql.contains("uq_notification_event"));
        assertTrue(sql.contains("uq_todo_event"));
        assertTrue(sql.contains("uq_audit_event_key"));
        assertTrue(sql.contains("uq_audit_idempotency"));
        assertTrue(sql.contains("CREATE TABLE auth_refresh_token"));
        assertTrue(sql.contains("RANDOM_BYTES(16)"));
    }

    @Test
    void usesExplicitEntityIdMappingsAndVerifiedIsCurrentExceptions() throws NoSuchFieldException {
        assertDefaultId(Organizer.class, "organizer_id");
        assertDefaultId(FoodMarket.class, "market_id");
        assertDefaultId(AuthRefreshToken.class, "auth_refresh_token_id");
        assertDefaultId(OrganizerMember.class, "organizer_member_id");
        assertDefaultId(MarketAuthorization.class, "market_authorization_id");
        assertDefaultId(ActivityReviewerAssignment.class, "assignment_id");
        assertDefaultId(Notification.class, "notification_id");
        assertDefaultId(TodoItem.class, "todo_item_id");
        assertDefaultId(AuditLog.class, "audit_log_id");

        assertEquals("is_current", OrganizerMember.class.getDeclaredField("current")
                .getAnnotation(TableField.class).value());
        assertEquals("is_current", MarketAuthorization.class.getDeclaredField("current")
                .getAnnotation(TableField.class).value());
        assertEquals("is_current", ActivityReviewerAssignment.class.getDeclaredField("current")
                .getAnnotation(TableField.class).value());
    }

    @Test
    void mapperSqlDoesNotUseSelectStar() throws IOException {
        Path mapperRoot = Path.of("src/main/resources/mapper");
        try (var paths = Files.walk(mapperRoot)) {
            assertTrue(paths.filter(path -> path.toString().endsWith(".xml"))
                    .map(path -> read(path).toUpperCase())
                    .noneMatch(sql -> sql.contains("SELECT *")));
        }
    }

    private static void assertDefaultId(Class<?> type, String column) throws NoSuchFieldException {
        assertFalse(type.isAnnotationPresent(TableName.class));
        TableId id = type.getDeclaredField("id").getAnnotation(TableId.class);
        assertEquals(column, id.value());
        assertEquals(IdType.NONE, id.type());
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
