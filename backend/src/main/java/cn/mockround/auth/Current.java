package cn.mockround.auth;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

public final class Current {
    private Current() {}

    public static Jwt token() {
        return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    public static long id() {
        return Long.parseLong(token().getSubject());
    }
}
