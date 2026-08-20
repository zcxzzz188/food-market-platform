package com.zcx.service.objectstorage;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 通过本机 HTTP S3 兼容替身验证签名适配器的上传、HEAD、读取和删除边界。 */
class S3CompatibleObjectStoreTest {

    @Test
    void performsPrivateObjectLifecycleWithoutPhysicalUrlExposure() throws Exception {
        byte[] content = "%PDF-1.7\ncontract".getBytes(StandardCharsets.US_ASCII);
        String objectRef = "obj_11111111111111111111111111111111";
        String sha256 = sha256(content);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("PUT".equals(exchange.getRequestMethod()) && ("/bucket".equals(path)
                    || ("/bucket/" + objectRef).equals(path))) {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(200, -1);
            } else if ("HEAD".equals(exchange.getRequestMethod()) && ("/bucket/" + objectRef).equals(path)) {
                exchange.getResponseHeaders().set("Content-Type", "application/pdf");
                exchange.getResponseHeaders().set("Content-Length", Integer.toString(content.length));
                exchange.getResponseHeaders().set("x-amz-meta-sha256", sha256);
                exchange.sendResponseHeaders(200, -1);
            } else if ("GET".equals(exchange.getRequestMethod()) && ("/bucket/" + objectRef).equals(path)) {
                exchange.getResponseHeaders().set("Content-Type", "application/pdf");
                exchange.getResponseHeaders().set("Content-Length", Integer.toString(content.length));
                exchange.sendResponseHeaders(200, content.length);
                exchange.getResponseBody().write(content);
            } else if ("DELETE".equals(exchange.getRequestMethod()) && ("/bucket/" + objectRef).equals(path)) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
            exchange.close();
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            S3CompatibleObjectStore store = new S3CompatibleObjectStore(
                    endpoint, "bucket", "access", "secret", "us-east-1");
            PrivateObjectStore.StoredObject uploaded = store.put(objectRef, content, "application/pdf");
            assertEquals(objectRef, uploaded.objectRef());
            assertEquals(sha256, uploaded.sha256());
            PrivateObjectStore.StoredObject headed = store.head(objectRef);
            assertEquals(sha256, headed.sha256());
            assertEquals(content.length, headed.sizeBytes());
            PrivateObjectStore.StoredObject read = store.read(objectRef);
            assertNotNull(read.content());
            assertArrayEquals(content, read.content().readAllBytes());
            store.delete(objectRef);
        } finally {
            server.stop(0);
        }
    }

    private String sha256(byte[] value) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value));
    }
}
