package com.zcx.service.identity;

/** Slice 0 唯一允许使用的既有固定角色代码。 */
public final class RoleCodes {

    public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    public static final String PLATFORM_CERT_REVIEWER = "PLATFORM_CERT_REVIEWER";
    public static final String ORGANIZER_ADMIN = "ORGANIZER_ADMIN";
    public static final String ORGANIZER_STAFF = "ORGANIZER_STAFF";
    public static final String FOOD_MERCHANT = "FOOD_MERCHANT";

    private RoleCodes() {
    }

    public static boolean isApproved(String roleCode) {
        return PLATFORM_ADMIN.equals(roleCode)
                || PLATFORM_CERT_REVIEWER.equals(roleCode)
                || ORGANIZER_ADMIN.equals(roleCode)
                || ORGANIZER_STAFF.equals(roleCode)
                || FOOD_MERCHANT.equals(roleCode);
    }
}
