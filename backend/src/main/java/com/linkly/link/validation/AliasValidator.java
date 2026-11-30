package com.linkly.link.validation;

import com.linkly.link.exception.LinkException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class AliasValidator {

    private static final Pattern ALIAS_PATTERN = Pattern.compile("[A-Za-z0-9_-]{3,30}");
    private static final Set<String> RESERVED_ALIASES = Set.of(
            "api",
            "login",
            "register",
            "refresh",
            "logout",
            "admin",
            "health",
            "actuator",
            "swagger-ui",
            "v3",
            "auth");

    public String validate(String alias) {
        if (alias == null) {
            return null;
        }
        if (!ALIAS_PATTERN.matcher(alias).matches()
                || RESERVED_ALIASES.contains(alias.toLowerCase(Locale.ROOT))) {
            throw new LinkException(HttpStatus.BAD_REQUEST, "Alias is invalid or reserved");
        }
        return alias;
    }
}
