/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

final class IssuerStores {
    private IssuerStores() {
    }

    static final class Authorizations implements OAuth2AuthorizationService {
        private final InMemoryOAuth2AuthorizationService delegate = new InMemoryOAuth2AuthorizationService();
        private final Map<String, Entry> entries = new LinkedHashMap<>();
        private final int capacity;

        private record Entry(OAuth2Authorization authorization, long expiresAt) {
        }

        Authorizations(int capacity) {
            this.capacity = capacity;
        }

        private void expire() {
            long now = System.nanoTime();
            var iterator = entries.values().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (now - entry.expiresAt() >= 0) {
                    delegate.remove(entry.authorization());
                    iterator.remove();
                }
            }
        }

        @Override
        public synchronized void save(OAuth2Authorization authorization) {
            expire();
            if (!entries.containsKey(authorization.getId()) && entries.size() >= capacity)
                throw new OAuth2AuthenticationException(new OAuth2Error("temporarily_unavailable"));
            delegate.save(authorization);
            entries.put(authorization.getId(),
                    new Entry(authorization, System.nanoTime() + Duration.ofMinutes(10).toNanos()));
        }

        @Override
        public synchronized void remove(OAuth2Authorization authorization) {
            entries.remove(authorization.getId());
            delegate.remove(authorization);
        }

        @Override
        public synchronized OAuth2Authorization findById(String id) {
            expire();
            return delegate.findById(id);
        }

        @Override
        public synchronized OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
            expire();
            return delegate.findByToken(token, type);
        }
    }

    static final class Consents implements OAuth2AuthorizationConsentService {
        private record Key(String client, String principal) {
        }

        private final Map<Key, OAuth2AuthorizationConsent> entries = new LinkedHashMap<>();
        private final int capacity;

        Consents(int capacity) {
            this.capacity = capacity;
        }

        @Override
        public synchronized void save(OAuth2AuthorizationConsent consent) {
            var key = new Key(consent.getRegisteredClientId(), consent.getPrincipalName());
            if (!entries.containsKey(key) && entries.size() >= capacity)
                entries.remove(entries.keySet().iterator().next());
            entries.put(key, consent);
        }

        @Override
        public synchronized void remove(OAuth2AuthorizationConsent consent) {
            entries.remove(new Key(consent.getRegisteredClientId(), consent.getPrincipalName()));
        }

        @Override
        public synchronized OAuth2AuthorizationConsent findById(String client, String principal) {
            return entries.get(new Key(client, principal));
        }
    }
}
