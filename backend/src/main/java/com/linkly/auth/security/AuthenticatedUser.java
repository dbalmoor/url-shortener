package com.linkly.auth.security;

import java.security.Principal;

public record AuthenticatedUser(long userId, String role) implements Principal {

    @Override
    public String getName() {
        return Long.toString(userId);
    }
}
