package com.social.twitter.authentication.internal.controller;

import com.social.twitter.authentication.AuthenticatedUser;
import com.social.twitter.authentication.UserService;
import com.social.twitter.authentication.internal.dto.DeleteAccountRequest;
import com.social.twitter.authentication.internal.entity.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserControllerTest {

    private UserService userService;
    private PasswordEncoder passwordEncoder;
    private UserController controller;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        passwordEncoder = mock(PasswordEncoder.class);
        controller = new UserController(userService, passwordEncoder);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(Long userId) {
        AuthenticatedUser principal = () -> userId;
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private User user(Long userId) {
        return User.builder()
                .userId(userId)
                .username("alice")
                .password("encoded-password")
                .build();
    }

    @Test
    void unauthenticatedUserCannotDeleteAccount() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = controller.deleteAccount(new DeleteAccountRequest("correct"), request, response);

        assertEquals("failure: user not found", result);
        verifyNoInteractions(userService, passwordEncoder);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void incorrectPasswordDoesNotModifyDataOrInvalidateSession() {
        authenticateAs(7L);
        User alice = user(7L);
        when(userService.getUserByUserId(7L)).thenReturn(alice);
        when(passwordEncoder.matches("wrong", "encoded-password")).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = controller.deleteAccount(new DeleteAccountRequest("wrong"), request, response);

        assertEquals("failure: incorrect password", result);
        verify(userService, never()).deleteUserAccount(anyLong());
        assertFalse(session.isInvalid());
        assertNull(response.getCookie("JSESSIONID"));
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void correctPasswordDeletesAuthenticatedUsersAccountAndInvalidatesSession() {
        authenticateAs(7L);
        User alice = user(7L);
        when(userService.getUserByUserId(7L)).thenReturn(alice);
        when(passwordEncoder.matches("correct", "encoded-password")).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = controller.deleteAccount(new DeleteAccountRequest("correct"), request, response);

        assertEquals("success", result);
        verify(userService).deleteUserAccount(7L);
        verify(userService, never()).getUserByUsername(anyString());
        verify(userService, never()).getUserByUserId(99L);
        assertTrue(session.isInvalid());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNotNull(response.getCookie("JSESSIONID"));
        assertEquals(0, response.getCookie("JSESSIONID").getMaxAge());
    }

    @Test
    void missingUserReturnsFailureWithoutDeletion() {
        authenticateAs(7L);
        when(userService.getUserByUserId(7L)).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = controller.deleteAccount(new DeleteAccountRequest("correct"), request, response);

        assertEquals("failure: user not found", result);
        verify(userService, never()).deleteUserAccount(anyLong());
    }

    @Test
    void serviceFailureReturnsFailureAndDoesNotInvalidateSession() {
        authenticateAs(7L);
        User alice = user(7L);
        when(userService.getUserByUserId(7L)).thenReturn(alice);
        when(passwordEncoder.matches("correct", "encoded-password")).thenReturn(true);
        doThrow(new RuntimeException("cleanup failed")).when(userService).deleteUserAccount(7L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = controller.deleteAccount(new DeleteAccountRequest("correct"), request, response);

        assertEquals("failure: could not delete", result);
        assertFalse(session.isInvalid());
        assertNull(response.getCookie("JSESSIONID"));
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
