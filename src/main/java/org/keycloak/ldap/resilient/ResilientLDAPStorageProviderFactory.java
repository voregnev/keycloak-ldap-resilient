package org.keycloak.ldap.resilient;

import java.util.ArrayList;
import java.util.List;

import org.keycloak.component.ComponentModel;
import org.keycloak.component.ComponentValidationException;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.LDAPConstants;
import org.keycloak.models.RealmModel;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.provider.ProviderConfigurationBuilder;
import org.keycloak.storage.ldap.LDAPStorageProvider;
import org.keycloak.storage.ldap.LDAPStorageProviderFactory;

/**
 * Overrides stock LDAP User Storage ({@code providerId=ldap}) so Admin UI keeps
 * full LDAP screens (mappers, Test connection, Kerberos, sync, …).
 *
 * <p>Adds {@code loginDomains} routing + soft-fail on LDAP connectivity errors.
 */
public class ResilientLDAPStorageProviderFactory extends LDAPStorageProviderFactory {

    /** Must stay {@code ldap} — Admin Console routes full UI only for this id. */
    public static final String PROVIDER_ID = LDAPConstants.LDAP_PROVIDER;

    private static final List<ProviderConfigProperty> EXTRA_PROPERTIES = ProviderConfigurationBuilder.create()
            .property()
            .name(LoginDomainConfig.LOGIN_DOMAINS)
            .label("Login domains")
            .helpText(
                    "Comma/space-separated email/UPN domains this federation serves "
                            + "(e.g. corp-a.example.com,corp-b.example.org). "
                            + "If set: only logins with matching domain after @ are queried; "
                            + "bare usernames (no @) skip this federation. "
                            + "If empty: federation is queried for any login (legacy/common).")
            .type(ProviderConfigProperty.STRING_TYPE)
            .add()
            .build();

    @Override
    public void validateConfiguration(KeycloakSession session, RealmModel realm, ComponentModel config)
            throws ComponentValidationException {
        super.validateConfiguration(session, realm, config);
        normalizeLoginDomains(config);
    }

    static void normalizeLoginDomains(ComponentModel config) {
        if (config.getConfig() == null) {
            return;
        }
        String raw = config.getConfig().getFirst(LoginDomainConfig.LOGIN_DOMAINS);
        if (raw == null || raw.isBlank()) {
            config.getConfig().remove(LoginDomainConfig.LOGIN_DOMAINS);
            return;
        }
        LoginDomainConfig parsed = LoginDomainConfig.from(config);
        if (parsed.isEmpty()) {
            config.getConfig().remove(LoginDomainConfig.LOGIN_DOMAINS);
            return;
        }
        config.getConfig().putSingle(LoginDomainConfig.LOGIN_DOMAINS, String.join(",", parsed.domains()));
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public int order() {
        return 100;
    }

    @Override
    public String getHelpText() {
        return "LDAP (resilient): domain routing via loginDomains + soft-fail on communication errors";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        List<ProviderConfigProperty> props = new ArrayList<>(super.getConfigProperties());
        props.addAll(EXTRA_PROPERTIES);
        return props;
    }

    @Override
    public LDAPStorageProvider create(KeycloakSession session, ComponentModel model) {
        LDAPStorageProvider stock = super.create(session, model);
        return new ResilientLDAPStorageProvider(this, session, model, stock.getLdapIdentityStore());
    }
}
