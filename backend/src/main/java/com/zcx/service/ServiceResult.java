package com.zcx.service;

/** 写操作结果及七日幂等回放标识。 */
public record ServiceResult<T>(T data, boolean replayed) {
}
