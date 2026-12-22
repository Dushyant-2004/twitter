package com.social.twitter.orchestration.service;

import com.social.twitter.connections.ConnectionService;
import com.social.twitter.posting.bookmarks.BookmarkService;
import com.social.twitter.posting.likes.LikeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class OrchestrationServiceImplTest {

    private LikeService likeService;
    private BookmarkService bookmarkService;
    private ConnectionService connectionService;
    private OrchestrationServiceImpl orchestrationService;

    @BeforeEach
    void setUp() {
        likeService = mock(LikeService.class);
        bookmarkService = mock(BookmarkService.class);
        connectionService = mock(ConnectionService.class);
        orchestrationService = new OrchestrationServiceImpl(likeService, bookmarkService, connectionService);
    }

    @Test
    void deleteUserAccountAndLikesAndConnectionsDeletesLikesBookmarksAndConnectionsInOrder() {
        orchestrationService.deleteUserAccountAndLikesAndConnections(3L);

        InOrder order = inOrder(likeService, bookmarkService, connectionService);
        order.verify(likeService).deleteAllLikesByUserId(3L);
        order.verify(bookmarkService).deleteAllBookmarksByUserId(3L);
        order.verify(connectionService).deleteAllConnectionsByUserId(3L);
    }

    @Test
    void cleanupFailurePropagatesAndStopsRemainingCleanup() {
        RuntimeException failure = new RuntimeException("like cleanup failed");
        doThrow(failure).when(likeService).deleteAllLikesByUserId(3L);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> orchestrationService.deleteUserAccountAndLikesAndConnections(3L));

        assertSame(failure, thrown);
        verify(bookmarkService, never()).deleteAllBookmarksByUserId(3L);
        verify(connectionService, never()).deleteAllConnectionsByUserId(3L);
    }

    @Test
    void deleteUserAccountAndLikesAndConnectionsIsTransactional() throws NoSuchMethodException {
        Method method = OrchestrationServiceImpl.class.getMethod(
                "deleteUserAccountAndLikesAndConnections", Long.class);

        assertNotNull(method.getAnnotation(Transactional.class));
    }
}
