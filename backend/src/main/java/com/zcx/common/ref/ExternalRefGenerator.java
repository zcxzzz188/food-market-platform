package com.zcx.common.ref;

import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/** 生成不可由内部主键、登录标识或手机号推导的外部引用。 */
@Component
public class ExternalRefGenerator {

    private final SecureRandom secureRandom = new SecureRandom();
    private final HexFormat hexFormat = HexFormat.of();

    public String generate(String prefix) {
        byte[] value = new byte[16];
        secureRandom.nextBytes(value);
        return prefix + "_" + hexFormat.formatHex(value);
    }
}
