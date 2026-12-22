package com.social.twitter.authentication;

/**
 * Public view of an authenticated user that exposes the immutable user ID.
 */
public interface AuthenticatedUser {

    Long getUserId();
}
