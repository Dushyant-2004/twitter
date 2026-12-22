package com.social.twitter.posting.bookmarks.internal.service;

import com.social.twitter.posting.bookmarks.internal.repository.BookmarkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookmarkServiceImplTest {

    private BookmarkRepository bookmarkRepository;
    private BookmarkServiceImpl bookmarkService;

    @BeforeEach
    void setUp() {
        bookmarkRepository = mock(BookmarkRepository.class);
        bookmarkService = new BookmarkServiceImpl();
        ReflectionTestUtils.setField(bookmarkService, "bookmarkRepository", bookmarkRepository);
    }

    @Test
    void deleteAllBookmarksByUserIdUsesBulkDelete() {
        when(bookmarkRepository.deleteAllByUserId(4L)).thenReturn(3);

        bookmarkService.deleteAllBookmarksByUserId(4L);

        verify(bookmarkRepository).deleteAllByUserId(4L);
    }

    @Test
    void deleteAllBookmarksByUserIdPropagatesFailure() {
        RuntimeException failure = new RuntimeException("bookmark delete failed");
        when(bookmarkRepository.deleteAllByUserId(4L)).thenThrow(failure);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> bookmarkService.deleteAllBookmarksByUserId(4L));

        assertSame(failure, thrown);
    }

    @Test
    void deleteAllBookmarksByUserIdIsTransactional() throws NoSuchMethodException {
        Method method = BookmarkServiceImpl.class.getMethod("deleteAllBookmarksByUserId", Long.class);

        assertNotNull(method.getAnnotation(Transactional.class));
    }
}
