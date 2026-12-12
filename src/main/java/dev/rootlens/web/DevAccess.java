package dev.rootlens.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Access check for developer surfaces (/dev console actions, reindex).
 * The Dec 11 review flagged the submission's open /dev console; here, when
 * ROOTLENS_DEV_TOKEN is set, developer actions require the matching
 * X-Dev-Token header. Unset means local demo mode, stated plainly.
 */
@Component
public class DevAccess {

    private final String token;

    public DevAccess(@Value("${rootlens.dev-token:}") String token) {
        this.token = token;
    }

    public void require(String presentedToken) {
        if (token == null || token.isBlank()) {
            return;
        }
        if (!token.equals(presentedToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Developer token required (X-Dev-Token header)");
        }
    }
}
