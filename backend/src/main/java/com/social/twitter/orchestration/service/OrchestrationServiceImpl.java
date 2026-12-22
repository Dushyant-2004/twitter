package com.social.twitter.orchestration.service;

import com.social.twitter.connections.ConnectionService;
import com.social.twitter.orchestration.OrchestrationService;
import com.social.twitter.posting.bookmarks.BookmarkService;
import com.social.twitter.posting.likes.LikeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Service
public class OrchestrationServiceImpl implements OrchestrationService {

    private final LikeService likeService;
    private final BookmarkService bookmarkService;
    private final ConnectionService connectionService;

    @Override
    @Transactional
    public void deleteUserAccountAndLikesAndConnections(Long userId) {
        likeService.deleteAllLikesByUserId(userId);
        bookmarkService.deleteAllBookmarksByUserId(userId);
        connectionService.deleteAllConnectionsByUserId(userId);
    }

}
