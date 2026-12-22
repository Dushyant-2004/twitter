package com.social.twitter.posting.likes.internal.service;

import com.social.twitter.notification.NotificationService;
import com.social.twitter.posting.likes.internal.repository.LikeRepository;
import com.social.twitter.posting.posts.internal.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LikeServiceImplTest {

    private LikeRepository likeRepository;
    private LikeServiceImpl likeService;

    @BeforeEach
    void setUp() {
        likeRepository = mock(LikeRepository.class);
        likeService = new LikeServiceImpl(likeRepository, mock(PostRepository.class), mock(NotificationService.class));
    }

    @Test
    void deleteAllLikesByUserIdUsesBulkDelete() {
        when(likeRepository.deleteAllByUserId(4L)).thenReturn(2);

        likeService.deleteAllLikesByUserId(4L);

        verify(likeRepository).deleteAllByUserId(4L);
    }

    @Test
    void deleteAllLikesByUserIdPropagatesFailure() {
        RuntimeException failure = new RuntimeException("like delete failed");
        when(likeRepository.deleteAllByUserId(4L)).thenThrow(failure);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> likeService.deleteAllLikesByUserId(4L));

        assertSame(failure, thrown);
    }

    @Test
    void deleteAllLikesByUserIdIsTransactional() throws NoSuchMethodException {
        Method method = LikeServiceImpl.class.getMethod("deleteAllLikesByUserId", Long.class);

        assertNotNull(method.getAnnotation(Transactional.class));
    }
}
