package org.keycloak.ldap.resilient;

import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jboss.logging.Logger;
import org.keycloak.component.ComponentModel;
import org.keycloak.models.GroupModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;
import org.keycloak.storage.StorageId;
import org.keycloak.storage.ldap.LDAPStorageProvider;
import org.keycloak.storage.ldap.LDAPStorageProviderFactory;
import org.keycloak.storage.ldap.idm.model.LDAPObject;
import org.keycloak.storage.ldap.idm.store.ldap.LDAPIdentityStore;

/**
 * Stock LDAP federation with:
 * <ul>
 *   <li>domain routing via {@code loginDomains}</li>
 *   <li>soft-fail on LDAP connectivity errors (return null / empty instead of failing the whole login)</li>
 * </ul>
 */
public class ResilientLDAPStorageProvider extends LDAPStorageProvider {

    private static final Logger logger = Logger.getLogger(ResilientLDAPStorageProvider.class);

    private final LoginDomainConfig loginDomains;

    public ResilientLDAPStorageProvider(
            LDAPStorageProviderFactory factory,
            KeycloakSession session,
            ComponentModel model,
            LDAPIdentityStore ldapIdentityStore) {
        super(factory, session, model, ldapIdentityStore);
        this.loginDomains = LoginDomainConfig.from(model);
    }

    @Override
    public UserModel getUserByUsername(RealmModel realm, String username) {
        if (!loginDomains.accepts(username)) {
            logger.debugf(
                    "Skipping LDAP federation [%s] for username [%s] (loginDomains=%s)",
                    getModel().getName(), username, loginDomains.domains());
            return null;
        }
        return softFailLookup("getUserByUsername", username, () -> super.getUserByUsername(realm, username));
    }

    @Override
    public UserModel getUserByEmail(RealmModel realm, String email) {
        if (!loginDomains.accepts(email)) {
            logger.debugf(
                    "Skipping LDAP federation [%s] for email [%s] (loginDomains=%s)",
                    getModel().getName(), email, loginDomains.domains());
            return null;
        }
        return softFailLookup("getUserByEmail", email, () -> super.getUserByEmail(realm, email));
    }

    @Override
    public UserModel getUserById(RealmModel realm, String id) {
        return softFailLookup("getUserById", id, () -> {
            UserModel alreadyLoadedInSession = getUserManager().getManagedProxiedUser(id);
            if (alreadyLoadedInSession != null) {
                return alreadyLoadedInSession;
            }
            StorageId storageId = new StorageId(id);
            LDAPObject ldapUser = loadLDAPUserByUsername(realm, storageId.getExternalId());
            if (ldapUser == null) {
                return null;
            }
            return importUserFromLDAP(session, realm, ldapUser);
        });
    }

    @Override
    public UserModel validate(RealmModel realm, UserModel local) {
        try {
            return super.validate(realm, local);
        } catch (RuntimeException e) {
            if (CommunicationFailure.isCommunicationFailure(e)) {
                logger.warnf(
                        e,
                        "LDAP communication failure in federation [%s] during validate for user [%s]; keeping local user",
                        getModel().getName(),
                        local != null ? local.getUsername() : null);
                return local;
            }
            throw e;
        }
    }

    @Override
    public Stream<UserModel> searchForUserStream(
            RealmModel realm, Map<String, String> params, Integer firstResult, Integer maxResults) {
        return softFailStream(
                "searchForUserStream",
                () -> super.searchForUserStream(realm, params, firstResult, maxResults));
    }

    @Override
    public Stream<UserModel> searchForUserByUserAttributeStream(RealmModel realm, String attrName, String attrValue) {
        return softFailStream(
                "searchForUserByUserAttributeStream",
                () -> super.searchForUserByUserAttributeStream(realm, attrName, attrValue));
    }

    @Override
    public Stream<UserModel> getGroupMembersStream(
            RealmModel realm, GroupModel group, Integer firstResult, Integer maxResults) {
        return softFailStream(
                "getGroupMembersStream",
                () -> super.getGroupMembersStream(realm, group, firstResult, maxResults));
    }

    @Override
    public Stream<UserModel> getRoleMembersStream(
            RealmModel realm, RoleModel role, Integer firstResult, Integer maxResults) {
        return softFailStream(
                "getRoleMembersStream",
                () -> super.getRoleMembersStream(realm, role, firstResult, maxResults));
    }

    private UserModel softFailLookup(String op, String key, Supplier<UserModel> action) {
        try {
            return action.get();
        } catch (RuntimeException e) {
            if (CommunicationFailure.isCommunicationFailure(e)) {
                logger.warnf(
                        e,
                        "LDAP communication failure in federation [%s] during %s for [%s]; treating as not found",
                        getModel().getName(),
                        op,
                        key);
                return null;
            }
            throw e;
        }
    }

    private Stream<UserModel> softFailStream(String op, Supplier<Stream<UserModel>> action) {
        try {
            Stream<UserModel> stream = action.get();
            if (stream == null) {
                return Stream.empty();
            }
            return stream.filter(Objects::nonNull).toList().stream();
        } catch (RuntimeException e) {
            if (CommunicationFailure.isCommunicationFailure(e)) {
                logger.warnf(
                        e,
                        "LDAP communication failure in federation [%s] during %s; returning empty",
                        getModel().getName(),
                        op);
                return Stream.empty();
            }
            throw e;
        }
    }
}
