package com.zcx.service.objectstorage;

import java.io.InputStream;

/** 私有 S3 Compatible 对象存储边界；业务层只接触不透明 objectRef。 */
public interface PrivateObjectStore {

    StoredObject put(String objectRef, byte[] content, String mime);

    StoredObject head(String objectRef);

    StoredObject read(String objectRef);

    void delete(String objectRef);

    record StoredObject(String objectRef,
                        String mime,
                        long sizeBytes,
                        String sha256,
                        InputStream content) {
    }
}
