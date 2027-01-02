package com.example.mockbit.community.application.request;

import java.util.function.Supplier;

/**
 * 글에 붙이려고 올린 파일 하나.
 *
 * @param size    보낸 파일의 크기(바이트)
 * @param content 파일 내용을 읽는다. 크기와 장수를 먼저 확인한 뒤에 한 장씩 읽어, 여러 장을 한꺼번에 메모리에 올리지 않는다.
 */
public record PostImageUpload(long size, Supplier<byte[]> content) {
}
