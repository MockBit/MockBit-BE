package com.example.mockbit.community.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 글에 붙인 사진 한 장. 파일은 저장소에 있고, 여기에는 파일 이름과 화면이 자리를 잡는 데 쓰는 화소 크기를 적어 둔다.
 */
@Entity
@Getter
@Table(
        name = "post_images",
        uniqueConstraints = @UniqueConstraint(name = "uk_post_images_file", columnNames = "file_name"),
        indexes = @Index(name = "idx_post_images_post", columnList = "post_id, sort_order")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    /** 글 안에서 보여 줄 순서. 0부터 센다. */
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "file_name", nullable = false, length = 40)
    private String fileName;

    /** 저장된 사진의 화소 크기 */
    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    public PostImage(Long postId, int sortOrder, String fileName, int width, int height) {
        this.postId = postId;
        this.sortOrder = sortOrder;
        this.fileName = fileName;
        this.width = width;
        this.height = height;
    }
}
