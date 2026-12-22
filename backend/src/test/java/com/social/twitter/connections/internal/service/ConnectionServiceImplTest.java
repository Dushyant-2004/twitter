package com.social.twitter.connections.internal.service;

import com.social.twitter.connections.internal.repository.ConnectionRepository;
import com.social.twitter.notification.NotificationService;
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

class ConnectionServiceImplTest {

    private ConnectionRepository connectionRepository;
    private ConnectionServiceImpl connectionService;

    @BeforeEach
    void setUp() {
        connectionRepository = mock(ConnectionRepository.class);
        connectionService = new ConnectionServiceImpl(connectionRepository, mock(NotificationService.class));
    }

    @Test
    void deleteAllConnectionsByUserIdUsesBulkDelete() {
        when(connectionRepository.deleteAllByUserId(6L)).thenReturn(4);

        connectionService.deleteAllConnectionsByUserId(6L);

        verify(connectionRepository).deleteAllByUserId(6L);
    }

    @Test
    void deleteAllConnectionsByUserIdPropagatesFailure() {
        RuntimeException failure = new RuntimeException("connection delete failed");
        when(connectionRepository.deleteAllByUserId(6L)).thenThrow(failure);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> connectionService.deleteAllConnectionsByUserId(6L));

        assertSame(failure, thrown);
    }

    @Test
    void deleteAllConnectionsByUserIdIsTransactional() throws NoSuchMethodException {
        Method method = ConnectionServiceImpl.class.getMethod("deleteAllConnectionsByUserId", Long.class);

        assertNotNull(method.getAnnotation(Transactional.class));
    }
}
