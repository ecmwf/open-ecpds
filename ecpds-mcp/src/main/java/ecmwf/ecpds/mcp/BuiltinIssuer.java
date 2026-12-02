/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.Serializable;
import java.security.Principal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import ecmwf.ecpds.api.OperationalApi;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableWebSecurity
class BuiltinIssuer {
    // Spring's default authorization/code and consent services are in-memory:
    // restart invalidates pending grants and consent, not a durable issuance deployment.
    record Login(String name, String binding) implements Principal, Serializable {
        @Override
        public String getName() {
            return name;
        }
    }

    @Bean
    SecurityFilterChain issuerChain(HttpSecurity http, Settings settings) throws Exception {
        var authorization = new OAuth2AuthorizationServerConfigurer();
        authorization.authorizationEndpoint(
                endpoint -> endpoint.authenticationProviders(providers -> providers.forEach(provider -> {
                    if (provider instanceof OAuth2AuthorizationCodeRequestAuthenticationProvider code) {
                        code.setAuthenticationValidator(
                                new OAuth2AuthorizationCodeRequestAuthenticationValidator().andThen(context -> {
                                    OAuth2AuthorizationCodeRequestAuthenticationToken request = context
                                            .getAuthentication();
                                    Object requested = request.getAdditionalParameters().get("resource");
                                    if (!validResource(settings, context.getRegisteredClient().getClientId(), requested,
                                            request.getScopes())) {
                                        throw new OAuth2AuthorizationCodeRequestAuthenticationException(
                                                new OAuth2Error("invalid_target"), context.getAuthentication());
                                    }
                                }));
                    }
                })));
        authorization.authorizationServerMetadataEndpoint(
                endpoint -> endpoint.authorizationServerMetadataCustomizer(metadata -> metadata.claims(claims -> {
                    claims.put("grant_types_supported", List.of("authorization_code"));
                    claims.put("response_types_supported", List.of("code"));
                    claims.put("token_endpoint_auth_methods_supported", List.of("none"));
                    claims.put("code_challenge_methods_supported", List.of("S256"));
                    var scopes = new ArrayList<>(
                            List.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE));
                    if (settings.knowledgeEnabled)
                        scopes.add(Settings.KNOWLEDGE_SCOPE);
                    if (settings.clientScopes.values().stream()
                            .anyMatch(value -> value.contains(Settings.ASSISTANT_SCOPE)))
                        scopes.add(Settings.ASSISTANT_SCOPE);
                    claims.put("scopes_supported", scopes);
                    claims.remove("registration_endpoint");
                    claims.remove("device_authorization_endpoint");
                    claims.remove("pushed_authorization_request_endpoint");
                    claims.remove("introspection_endpoint");
                    claims.remove("revocation_endpoint");
                })));
        http.securityMatcher(authorization.getEndpointsMatcher()).with(authorization, Customizer.withDefaults());
        http.securityContext(
                context -> context.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (request, response, exception) -> settings.host.requireLogin(request, response)))
                .addFilterAfter(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                            FilterChain chain) throws ServletException, java.io.IOException {
                        String subject = settings.host.authenticatedSubject(request);
                        String binding = subject == null ? null : settings.host.sessionBinding(request);
                        if (subject != null && !subject.isBlank() && binding != null && !binding.isBlank()
                                && settings.host.isSessionActive(subject, binding)) {
                            var authentication = UsernamePasswordAuthenticationToken
                                    .authenticated(new Login(subject, binding), null, List.of());
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                        }
                        chain.doFilter(request, response);
                    }
                }, SecurityContextHolderFilter.class);
        return http.build();
    }

    @Bean
    RegisteredClientRepository registeredClients(Settings settings) {
        var clients = new ArrayList<RegisteredClient>();
        settings.clientScopes.forEach((id, scopes) -> {
            if (settings.isPersonalTokenClient(id))
                return;
            var builder = RegisteredClient.withId(id).clientId(id)
                    .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .clientSettings(
                            ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(true).build())
                    .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(Duration.ofMinutes(5)).build());
            scopes.forEach(builder::scope);
            settings.clientRedirects.get(id).forEach(builder::redirectUri);
            clients.add(builder.build());
        });
        if (!clients.isEmpty())
            return new InMemoryRegisteredClientRepository(clients);
        return new RegisteredClientRepository() {
            public void save(RegisteredClient client) {
                throw new UnsupportedOperationException("Clients are configured by the administrator");
            }

            public RegisteredClient findById(String id) {
                return null;
            }

            public RegisteredClient findByClientId(String clientId) {
                return null;
            }
        };
    }

    @Bean
    OAuth2AuthorizationService authorizations(Settings settings) {
        return new IssuerStores.Authorizations(Math.max(64, Math.min(8192, settings.maxSessions * 16)));
    }

    @Bean
    OAuth2AuthorizationConsentService consents(Settings settings) {
        return new IssuerStores.Consents(Math.max(64, Math.min(8192, settings.maxSessions * 16)));
    }

    @Bean
    AuthorizationServerSettings issuerSettings(Settings settings) {
        return AuthorizationServerSettings.builder().issuer(settings.issuer).build();
    }

    @Bean
    JWKSource<SecurityContext> signingKeys(Settings settings) {
        return settings.signingKeys;
    }

    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> claims(Settings settings) {
        return context -> {
            if (!"access_token".equals(context.getTokenType().getValue()))
                return;
            if (!(context.getPrincipal().getPrincipal() instanceof Login login)
                    || !settings.host.isSessionActive(login.name(), login.binding())) {
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_grant"));
            }
            String clientId = context.getRegisteredClient().getClientId();
            OAuth2AuthorizationRequest request = context.getAuthorization()
                    .getAttribute(OAuth2AuthorizationRequest.class.getName());
            Object requested = request == null ? null : request.getAdditionalParameters().get("resource");
            if (!(context.getAuthorizationGrant() instanceof OAuth2AuthorizationCodeAuthenticationToken grant))
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_grant"));
            Object redeemed = grant.getAdditionalParameters().get("resource");
            if (request == null || !validResource(settings, clientId, requested, context.getAuthorizedScopes())
                    || (requested != null && !requested.equals(redeemed))
                    || (requested == null && redeemed != null && !settings.resource.equals(redeemed))) {
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_target"));
            }
            String audience = requested == null ? settings.resource : (String) requested;
            context.getJwsHeader().keyId(settings.signingKeyId);
            context.getClaims().subject(login.name()).audience(List.of(audience)).claim("azp", clientId)
                    .claim("client_id", clientId).claim("session_binding", login.binding())
                    .claim("scope", String.join(" ", context.getAuthorizedScopes()));
        };
    }

    static boolean validResource(Settings settings, String clientId, Object requested, java.util.Set<String> scopes) {
        if (settings.isPersonalTokenClient(clientId))
            return false;
        if (requested != null && !(requested instanceof String))
            return false;
        if (scopes.contains(Settings.ASSISTANT_SCOPE)) {
            return scopes.equals(java.util.Set.of(Settings.ASSISTANT_SCOPE)) && requested != null
                    && requested.equals(settings.assistantResources.get(clientId));
        }
        var mcpScopes = new java.util.HashSet<>(
                java.util.Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE));
        if (settings.knowledgeEnabled)
            mcpScopes.add(Settings.KNOWLEDGE_SCOPE);
        return (requested == null || settings.resource.equals(requested)) && mcpScopes.containsAll(scopes);
    }
}
