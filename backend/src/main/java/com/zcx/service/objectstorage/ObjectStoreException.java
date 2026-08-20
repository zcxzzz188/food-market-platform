package com.zcx.service.objectstorage;

/** 对象服务失败；不得被业务层解释为材料已成功形成。 */
public class ObjectStoreException extends RuntimeException {

    public ObjectStoreException(String message) {
        super(message);
    }

    public ObjectStoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
