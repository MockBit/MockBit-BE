package com.example.mockbit.community.application;

import com.example.mockbit.community.domain.Post;

/**
 * 한 가지 정렬 방식으로 글 목록을 읽는다. 정렬 방식마다 구현이 하나씩 있다.
 * 커서를 어떻게 만들고 읽을지는 구현이 정한다.
 */
public interface PostFeedReader {

    PostSort sort();

    CursorPage<Post> read(PostFeedScope scope, PageQuery query);
}
