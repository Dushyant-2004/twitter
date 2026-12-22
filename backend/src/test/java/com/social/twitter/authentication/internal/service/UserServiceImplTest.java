package com.social.twitter.authentication.internal.service;

import com.social.twitter.authentication.internal.repository.RoleRepository;
import com.social.twitter.authentication.internal.repository.UserRepository;
import com.social.twitter.orchestration.OrchestrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserServiceImplTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private RoleRepository roleRepository;
    private OrchestrationService orchestrationService;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        roleRepository = mock(RoleRepository.class);
        orchestrationService = mock(OrchestrationService.class);
        userService = new UserServiceImpl(userRepository, passwordEncoder, roleRepository, orchestrationService);
    }

    @Test
    void deleteUserAccountRunsCleanupRoleRemovalAndUserDeletionInOrder() {
        when(userRepository.existsById(5L)).thenReturn(true);

        userService.deleteUserAccount(5L);

        InOrder order = inOrder(orchestrationService, userRepository);
        order.verify(orchestrationService).deleteUserAccountAndLikesAndConnections(5L);
        order.verify(userRepository).deleteUserRolesByUserId(5L);
        order.verify(userRepository).deleteById(5L);
    }

    @Test
    void deleteUserAccountPropagatesCleanupFailureAndDoesNotDeleteUserOrRoles() {
        when(userRepository.existsById(5L)).thenReturn(true);
        doThrow(new RuntimeException("like cleanup failed"))
                .when(orchestrationService).deleteUserAccountAndLikesAndConnections(5L);

        assertThrows(RuntimeException.class, () -> userService.deleteUserAccount(5L));

        verify(userRepository, never()).deleteUserRolesByUserId(5L);
        verify(userRepository, never()).deleteById(5L);
    }

    @Test
    void deleteUserAccountRejectsUnknownUserWithoutCleanup() {
        when(userRepository.existsById(5L)).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> userService.deleteUserAccount(5L));

        verifyNoInteractions(orchestrationService);
        verify(userRepository, never()).deleteUserRolesByUserId(5L);
        verify(userRepository, never()).deleteById(5L);
    }

    @Test
    void deleteUserAccountIsTransactional() throws NoSuchMethodException {
        Method method = UserServiceImpl.class.getMethod("deleteUserAccount", Long.class);

        assertNotNull(method.getAnnotation(Transactional.class));
    }
}
