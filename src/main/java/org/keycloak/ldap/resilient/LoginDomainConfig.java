package org.keycloak.ldap.resilient;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.keycloak.component.ComponentModel;

/**
 * Parses {@code loginDomains} from a User Federation ComponentModel.
 *
 * <p>Empty / missing list means "common" federation: accept any login identifier
 * (same as stock LDAP for routing; soft-fail still applies).
 */
public final class LoginDomainConfig {

    public static final String LOGIN_DOMAINS = "loginDomains";

    private final Set<String> domains;

    private LoginDomainConfig(Set<String> domains) {
        this.domains = domains;
    }

    public static LoginDomainConfig from(ComponentModel model) {
        String raw = model.getConfig() != null ? model.getConfig().getFirst(LOGIN_DOMAINS) : null;
        if (raw == null || raw.isBlank()) {
            return new LoginDomainConfig(Collections.emptySet());
        }
        Set<String> parsed = Arrays.stream(raw.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new LoginDomainConfig(Collections.unmodifiableSet(parsed));
    }

    public boolean isEmpty() {
        return domains.isEmpty();
    }

    public Set<String> domains() {
        return domains;
    }

    /**
     * @param loginIdentifier username or email as typed by the user
     * @return true if this federation should query LDAP for the identifier
     */
    public boolean accepts(String loginIdentifier) {
        if (isEmpty()) {
            return true;
        }
        if (loginIdentifier == null || loginIdentifier.isBlank()) {
            return false;
        }
        int at = loginIdentifier.lastIndexOf('@');
        // Bare username skips federations with loginDomains set
        if (at < 0 || at == loginIdentifier.length() - 1) {
            return false;
        }
        String domain = loginIdentifier.substring(at + 1).trim().toLowerCase(Locale.ROOT);
        return domains.contains(domain);
    }
}
