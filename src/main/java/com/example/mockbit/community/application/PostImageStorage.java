package com.example.mockbit.community.application;

import java.util.Collection;
import java.util.Optional;

/**
 * 글에 붙인 사진 파일을 두는 곳. 지금은 서버 디스크이고, 나중에 외부 저장소로 바꿀 때 이 인터페이스만 새로 구현하면 된다.
 */
public interface PostImageStorage {

    void save(String fileName, byte[] content);

    Optional<byte[]> load(String fileName);

    /** 없는 파일이어도 조용히 지나간다. */
    void delete(String fileName);

    default void deleteAll(Collection<String> fileNames) {
        fileNames.forEach(this::delete);
    }
}
