package com.social.twitter.posting.likes.internal.repository;

import com.social.twitter.posting.likes.internal.entity.LikeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LikeRepository extends JpaRepository<LikeEntity, Long> {

    List<LikeEntity> findAllByLikedPost_PostId(Long likedPostId);

    Optional<LikeEntity> findByLikedPost_PostIdAndLikedByUserId(Long likedPostId, Long likedByUserid);

    List<LikeEntity> findAllByLikedByUserId(Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM LikeEntity l WHERE l.likedByUserId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
