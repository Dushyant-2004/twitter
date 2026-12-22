package com.social.twitter.posting.bookmarks.internal.repository;

import com.social.twitter.posting.bookmarks.internal.entity.BookmarkEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BookmarkRepository extends JpaRepository<BookmarkEntity, Long> {

    List<BookmarkEntity> findAllByBookmarkedByUserIdOrderByBookmarkedAtDesc(Long userId);

    List<BookmarkEntity> findAllByBookmarkedPost_PostId(Long postId);

    Optional<BookmarkEntity> findByBookmarkedPost_PostIdAndBookmarkedByUserId(Long bookmarkedPostId, Long bookmarkedByUserId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM BookmarkEntity b WHERE b.bookmarkedByUserId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
