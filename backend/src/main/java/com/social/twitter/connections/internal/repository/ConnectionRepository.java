package com.social.twitter.connections.internal.repository;

import com.social.twitter.connections.internal.entity.ConnectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConnectionRepository extends JpaRepository<ConnectionEntity, Long> {

    // Get all users that *userId* is following
    List<ConnectionEntity> findAllByFollowerId(Long userId);

    // Get all users that are following *userId*
    List<ConnectionEntity> findAllByFolloweeId(Long userId);

    Optional<ConnectionEntity> findByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    @Modifying
    @Query("DELETE FROM ConnectionEntity c WHERE c.followerId = :userId OR c.followeeId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}

