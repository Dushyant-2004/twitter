package com.social.twitter.authentication.internal.controller;

import com.social.twitter.authentication.AuthenticatedUser;
import com.social.twitter.authentication.internal.dto.DeleteAccountRequest;
import com.social.twitter.authentication.internal.entity.UpdatedUser;
import com.social.twitter.authentication.internal.entity.User;
import com.social.twitter.authentication.internal.entity.UserDTO;
import com.social.twitter.authentication.internal.entity.UserToDtoMapper;
import com.social.twitter.authentication.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/user")
public class UserController {

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;

    // get the current logged-in user information from this endpoint
    @GetMapping("/me")
    public UserDTO getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("User not authenticated");
        }

        String username = authentication.getName();
        User user = userService.getUserByUsername(username);
        return UserToDtoMapper.userToDTOMapper(user);
    }

    @GetMapping("{username}")
    public UserDTO getUserInformation(@PathVariable String username){
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("User not authenticated");
        }

        User user = userService.getUserByUsername(username);
        return UserToDtoMapper.userToDTOMapper(user);
    }

    @GetMapping("usernameAvailable")
    public boolean usernameAvailable(@RequestParam String username){
        User user = userService.getUserByUsername(username);
        return user == null;
    }

    @GetMapping("emailAvailable")
    public boolean emailAvailable(@RequestParam String email){
        User user = userService.getUserByEmail(email);
        return user == null;
    }

    @GetMapping("/getUserIdByUsername")
    public long getUserIdByUsername (@RequestParam String username){
        return userService.getUserByUsername(username).getUserId();
    }

    @PostMapping("/updateUserProfile")
    public UserDTO updateUserProfile(@RequestBody UpdatedUser updatedUser) {
        User savedUser = userService.updateUser(updatedUser);
        return UserToDtoMapper.userToDTOMapper(savedUser);
    }

    @GetMapping("/getUserByUserId")
    public UserDTO getUserByUserId(@RequestParam Long userId){
        User user = userService.getUserByUserId(userId);
        return UserToDtoMapper.userToDTOMapper(user);
    }


    @PostMapping("/updateUsername")
    public String updateUsername(@RequestParam String oldUsername,
                                 @RequestParam String newUsername,
                                 @RequestParam String password) {
        User userEntity = userService.getUserByUsername(oldUsername);
        if (userEntity == null) {
            return "failure: user not found";
        }

        if (!passwordEncoder.matches(password, userEntity.getPassword())) {
            return "failure: passwords don't match";
        }

        userEntity.setUsername(newUsername);
        userService.updateUser(userEntity);
        return "success";
    }

    @PostMapping("/changePassword")
    public String changePassword(@RequestParam String username,@RequestParam String oldPassword, @RequestParam String newPassword){
        User userEntity = userService.getUserByUsername(username);
        if (!passwordEncoder.matches(oldPassword, userEntity.getPassword())) {
            return "failure: passwords don't match";
        }
        else {
            userEntity.setPassword(passwordEncoder.encode(newPassword));
            userService.updateUser(userEntity);
            return "success";
        }
    }

    @PostMapping("/deleteAccount")
    public String deleteAccount(@Valid @RequestBody DeleteAccountRequest request,
                                HttpServletRequest httpRequest,
                                HttpServletResponse httpResponse) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)
                || authenticatedUser.getUserId() == null) {
            return "failure: user not found";
        }

        User userEntity = userService.getUserByUserId(authenticatedUser.getUserId());
        if (userEntity == null) {
            return "failure: user not found";
        }

        if (!passwordEncoder.matches(request.password(), userEntity.getPassword())) {
            return "failure: incorrect password";
        }

        try {
            // Posts, replies, quote posts and their media are intentionally preserved.
            userService.deleteUserAccount(userEntity.getUserId());
        } catch (Exception e) {
            log.error("Failed to delete account for user {}", userEntity.getUserId(), e);
            return "failure: could not delete";
        }

        // Invalidate the session only after the deletion transaction has committed.
        new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, authentication);
        new CookieClearingLogoutHandler("JSESSIONID").logout(httpRequest, httpResponse, authentication);
        return "success";
    }

}
