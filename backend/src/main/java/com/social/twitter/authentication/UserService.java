package com.social.twitter.authentication;

import com.social.twitter.authentication.internal.dto.RegistrationRequest;
import com.social.twitter.authentication.internal.entity.UpdatedUser;
import com.social.twitter.authentication.internal.entity.User;

import java.util.List;

public interface UserService {

    Long getUserIdByUsername(String username);
    User getUserByUserId(Long userId);
    User addUser(RegistrationRequest registrationRequest);
    User updateUser(UpdatedUser updatedUser);
    User updateUser(User user);
    User getUserByUsername(String username);
    User getUserByEmail(String email);
    void deleteUserAccount(Long userId);
    List<Long> getSuggestionsForFollowers(List<Long> followees, Long userId);
    List<Long> getUserSearchResult(String input);
}
