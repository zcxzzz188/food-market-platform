package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.api.Result;
import com.zcx.common.exception.ErrorCode;
import com.zcx.controller.audit.AuditHistoryController;
import com.zcx.controller.identity.AccountGovernanceController;
import com.zcx.controller.identity.IdentityAuthController;
import com.zcx.controller.identity.IdentityContextController;
import com.zcx.controller.market.MarketAuthorizationController;
import com.zcx.controller.market.MarketLifecycleController;
import com.zcx.controller.market.ReviewerAssignmentController;
import com.zcx.controller.notice.NoticeController;
import com.zcx.controller.organization.OrganizerCertificationController;
import com.zcx.controller.organization.OrganizerInvitationController;
import com.zcx.controller.organization.OrganizerMemberController;
import com.zcx.domain.dto.market.MarketQueryDTO;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.dto.organization.OrganizerCertificationQueryDTO;
import jakarta.annotation.Resource;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 统一响应、错误码、分页默认值和 Controller 注入边界门禁。 */
class UnifiedApiContractTest {

    @Test
    void organizerGovernanceOmitsInternalIdAndNoticeValidatesPathParameters() {
        assertFalse(Arrays.stream(com.zcx.domain.vo.organization.OrganizerCertificationViews.GovernanceEntry.class
                .getRecordComponents()).anyMatch(component -> component.getName().equals("organizerId")));
        assertNotNull(NoticeController.class.getAnnotation(org.springframework.validation.annotation.Validated.class));
    }

    @Test
    void resultHasExactlyCodeMsgAndDataAndErrorDataIsNull() throws Exception {
        assertEquals(List.of("code", "msg", "data"), Arrays.stream(Result.class.getRecordComponents())
                .map(component -> component.getName()).toList());
        JsonNode json = new ObjectMapper().valueToTree(Result.failure(ErrorCode.INVALID_QUERY));
        assertEquals(Set.of("code", "msg", "data"), iterableFieldNames(json));
        assertEquals(400002, json.get("code").intValue());
        assertTrue(json.get("msg").isTextual());
        assertTrue(json.get("data").isNull());
        assertNull(json.get("requestId"));
    }

    @Test
    void successfulResultUsesFrozenCodeMessageAndPreservesData() {
        String data = "payload";
        Result<String> withData = Result.success(data);
        Result<Void> empty = Result.success();

        assertEquals(200, withData.code());
        assertEquals(200, empty.code());
        assertEquals("操作成功", withData.msg());
        assertEquals("操作成功", empty.msg());
        assertEquals(data, withData.data());
        assertNull(empty.data());
    }

    @Test
    void errorCodesAreUniqueSixDigitsAndMatchHttpStatusPrefix() {
        Set<Integer> codes = new HashSet<>();
        for (ErrorCode errorCode : ErrorCode.values()) {
            assertTrue(errorCode.getCode() >= 100000 && errorCode.getCode() <= 999999);
            assertEquals(errorCode.getHttpStatus().value(), errorCode.getCode() / 1000);
            assertTrue(codes.add(errorCode.getCode()), "重复错误码：" + errorCode.getCode());
        }
    }

    @Test
    void concreteQueriesDefaultToFirstPageAndTenRows() {
        MarketQueryDTO market = new MarketQueryDTO();
        NotificationQueryDTO notification = new NotificationQueryDTO();
        OrganizerCertificationQueryDTO certification = new OrganizerCertificationQueryDTO();
        assertEquals(1, market.getPageNum());
        assertEquals(10, market.getPageSize());
        assertEquals(1, notification.getPageNum());
        assertEquals(10, notification.getPageSize());
        assertEquals(1, certification.getPageNum());
        assertEquals(10, certification.getPageSize());
    }

    @Test
    void controllersUseResourceInjectionAndDoNotDependOnMappers() {
        List<Class<?>> controllers = List.of(AuditHistoryController.class, AccountGovernanceController.class,
                IdentityAuthController.class, IdentityContextController.class, MarketAuthorizationController.class,
                MarketLifecycleController.class, ReviewerAssignmentController.class, NoticeController.class,
                OrganizerCertificationController.class, OrganizerInvitationController.class,
                OrganizerMemberController.class);
        for (Class<?> controller : controllers) {
            for (Field field : controller.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                assertNotNull(field.getAnnotation(Resource.class),
                        controller.getSimpleName() + "." + field.getName() + " 必须使用 @Resource");
                assertFalse(field.getType().getPackageName().contains(".mapper"),
                        controller.getSimpleName() + " 不得直接依赖 Mapper");
            }
        }
    }

    private Set<String> iterableFieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
