package com.social.twitter.posting.likes.internal.service;

import com.social.twitter.notification.NotificationService;
import com.social.twitter.posting.likes.LikeService;
import com.social.twitter.posting.likes.internal.entity.LikeEntity;
import com.social.twitter.posting.likes.internal.repository.LikeRepository;
import com.social.twitter.posting.posts.internal.entity.PostEntity;
import com.social.twitter.posting.posts.internal.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class LikeServiceImpl implements LikeService {

    private final LikeRepository likeRepository;
    private final PostRepository postRepository;
    private final NotificationService notificationService;

    @Override
    public LikeEntity saveLikeEntity(LikeEntity likeEntity) {
        LikeEntity savedLike = likeRepository.save(likeEntity);
        if (likeEntity.getLikedByUserId() != likeEntity.getLikedPost().getUserId()){
            notificationService.createLikeNotification(
                    likeEntity.getLikedPost().getUserId(),
                    likeEntity.getLikedByUserId(),
                    likeEntity.getLikedPost().getPostId());
        }
        return savedLike;
    }

    @Override
    public LikeEntity getLikeEntityById(Long likeId) {
        Optional<LikeEntity> optionalLikeEntity = likeRepository.findById(likeId);
        return optionalLikeEntity.orElse(null);
    }

    @Override
    public String deleteByLikeEntity(LikeEntity likeEntity) {
        try {
            likeRepository.delete(likeEntity);
            return "success";
        }
        catch (Exception e){
            log.error("Failed to delete like", e);
            return "failure";
        }
    }

    // THIS TO FIND LIKE ENTITY BY POST ID. TO CALCULATE NUMBER OF LIKES A POST HAS
    @Override
    public List<LikeEntity> getLikesByPostId(Long postId) {
        return likeRepository.findAllByLikedPost_PostId(postId);
    }

    // THIS IS TO FIND LIKE ENTITY BY LIKED POST ID AND LIKED BY USER ID
    @Override
    public LikeEntity getLikeEntityByLikedPostIdAndLikedByUserId(Long likedPostId, Long likedByUserid) {
        Optional<LikeEntity> optionalLikeEntity = likeRepository.findByLikedPost_PostIdAndLikedByUserId(likedPostId, likedByUserid);
        return optionalLikeEntity.orElse(null);
    }

    // THIS IS TO FIND ALL THE POSTS A USER HAS LIKED
    @Override
    public List<LikeEntity> getLikeEntityByLikedUserId(Long userId) {
        return likeRepository.findAllByLikedByUserId(userId);
    }

    @Override
    public List<PostEntity> getLikedPostEntityByUserId(Long userId) {
        List<PostEntity> posts = new ArrayList<>();
        List<LikeEntity> likes = likeRepository.findAllByLikedByUserId(userId);
        for (LikeEntity likeEntity: likes){
            posts.add(postRepository.findByPostId(likeEntity.getLikedPost().getPostId()));
        }
        return posts;
    }

    @Override
    public void deleteAllLikesByUserId(Long userId) {
        try {
            List<LikeEntity> likeEntities = getLikeEntityByLikedUserId(userId);
            for (LikeEntity likeEntity: likeEntities){
                deleteByLikeEntity(likeEntity);
            }
            log.info("Deleted all like entities for user {}", userId);
        }
        catch (Exception e){
            log.error("Failed to delete like entities for user {}", userId, e);
        }
    }
}
