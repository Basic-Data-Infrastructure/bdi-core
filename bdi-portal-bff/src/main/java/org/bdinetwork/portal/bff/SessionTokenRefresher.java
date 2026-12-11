package org.bdinetwork.portal.bff;

import java.time.Duration;

import jakarta.enterprise.context.ApplicationScoped;

import org.jboss.logging.Logger;

import io.quarkus.oidc.AccessTokenCredential;
import io.quarkus.oidc.AuthorizationCodeTokens;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.RefreshToken;
import io.quarkus.oidc.TokenStateManager;
import io.quarkus.oidc.runtime.CodeAuthenticationMechanism;
import io.quarkus.oidc.runtime.DefaultTenantConfigResolver;
import io.quarkus.oidc.runtime.DefaultTokenStateManager;
import io.quarkus.oidc.runtime.OidcUtils;
import io.quarkus.oidc.runtime.TenantConfigBean;
import io.quarkus.oidc.runtime.TenantConfigContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.CookieSameSite;
import io.vertx.core.http.impl.ServerCookie;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

/// Triggers programmatic token refresh on the OIDC provider when identity attributes change (e.g., locale update),
/// re-encrypts the new token state, and sets the updated session cookie on the response so subsequent page loads
/// immediately reflect the persisted claims.
@ApplicationScoped
public class SessionTokenRefresher {

    private static final Logger LOG = Logger.getLogger(SessionTokenRefresher.class);
    private static final Duration REFRESH_TIMEOUT = Duration.ofSeconds(10);
    private static final long DEFAULT_SESSION_AGE_SECONDS = Duration.ofMinutes(5).toSeconds();

    private final DefaultTenantConfigResolver resolver;
    private final TokenStateManager tokenStateManager;

    SessionTokenRefresher(DefaultTenantConfigResolver resolver, TokenStateManager tokenStateManager) {
        this.resolver = resolver;
        this.tokenStateManager = tokenStateManager;
    }

    /// Refreshes the OIDC tokens using the current session's refresh token and updates the session cookie on the Vert.x
    /// routing context. Fails gracefully (no exception thrown) if refresh fails or tenant is unconfigured.
    public void refreshSession(SecurityIdentity identity, RoutingContext routingContext) {
        if (!isValidContext(identity, routingContext)) {
            return;
        }

        try {
            String refreshToken = extractRefreshToken(identity);
            if (refreshToken == null || refreshToken.isBlank()) {
                LOG.debug("No refresh token available in the current session; skipping token refresh");
                return;
            }

            TenantConfigContext configContext = resolveTenantConfigContext(identity, routingContext);
            if (configContext == null) {
                LOG.debug("OIDC tenant is disabled or provider is not configured; skipping token refresh");
                return;
            }

            OidcTenantConfig oidcConfig = configContext.oidcConfig();
            AuthorizationCodeTokens newTokens = executeTokenRefresh(configContext, refreshToken);
            if (newTokens == null) {
                LOG.warn("OIDC token refresh returned null tokens");
                return;
            }

            long sessionAge = computeSessionAge(newTokens, oidcConfig);
            updateRoutingContext(routingContext, configContext, sessionAge);

            String cookieValue = createSessionCookieValue(routingContext, oidcConfig, newTokens);
            applySessionCookies(routingContext, oidcConfig, cookieValue, sessionAge);

            LOG.debug("OIDC session tokens refreshed successfully and session cookie updated");
        } catch (Exception e) {
            LOG.warn("Failed to refresh OIDC session tokens; continuing with existing session", e);
        }
    }

    private boolean isValidContext(SecurityIdentity identity, RoutingContext routingContext) {
        return identity != null && routingContext != null && resolver.getTenantConfigBean() != null;
    }

    private String extractRefreshToken(SecurityIdentity identity) {
        RefreshToken refreshToken = identity.getCredential(RefreshToken.class);
        if (refreshToken == null) {
            AccessTokenCredential accessToken = identity.getCredential(AccessTokenCredential.class);
            if (accessToken != null) {
                refreshToken = accessToken.getRefreshToken();
            }
        }
        return (refreshToken != null) ? refreshToken.getToken() : null;
    }

    private TenantConfigContext resolveTenantConfigContext(SecurityIdentity identity, RoutingContext routingContext) {
        TenantConfigBean tenantConfigBean = resolver.getTenantConfigBean();
        if (tenantConfigBean == null) {
            return null;
        }

        String tenantId = identity != null ? identity.getAttribute(OidcUtils.TENANT_ID_ATTRIBUTE) : null;
        if (tenantId == null && routingContext != null) {
            tenantId = routingContext.get(OidcUtils.TENANT_ID_ATTRIBUTE);
        }

        TenantConfigContext context = null;
        if (tenantId != null && !tenantId.isBlank() && !OidcUtils.DEFAULT_TENANT_ID.equals(tenantId)) {
            context = tenantConfigBean.getStaticTenant(tenantId);
            if (context == null) {
                context = tenantConfigBean.getDynamicTenant(tenantId);
            }
        }
        if (context == null) {
            context = tenantConfigBean.getDefaultTenant();
        }
        if (context == null || !context.oidcConfig().tenantEnabled() || context.provider() == null) {
            return null;
        }
        return context;
    }

    private AuthorizationCodeTokens executeTokenRefresh(TenantConfigContext context, String refreshToken) {
        AuthorizationCodeTokens newTokens = context.provider().refreshTokens(refreshToken)
                .await().atMost(REFRESH_TIMEOUT);
        if (newTokens != null && newTokens.getRefreshToken() == null) {
            newTokens.setRefreshToken(refreshToken);
        }
        return newTokens;
    }

    private long computeSessionAge(AuthorizationCodeTokens tokens, OidcTenantConfig oidcConfig) {
        long sessionAge = DEFAULT_SESSION_AGE_SECONDS;
        if (tokens.getIdToken() != null) {
            JsonObject idTokenJson = OidcUtils.decodeJwtContent(tokens.getIdToken());
            if (idTokenJson != null && idTokenJson.containsKey("exp") && idTokenJson.containsKey("iat")) {
                sessionAge = idTokenJson.getLong("exp") - idTokenJson.getLong("iat");
            }
        }
        if (oidcConfig.token().lifespanGrace().isPresent()) {
            sessionAge += oidcConfig.token().lifespanGrace().getAsInt();
        }
        if (oidcConfig.token().refreshExpired() && tokens.getRefreshToken() != null) {
            sessionAge += oidcConfig.authentication().sessionAgeExtension()
                    .orElse(Duration.ofMinutes(5)).getSeconds();
        }
        return sessionAge;
    }

    private void updateRoutingContext(
            RoutingContext routingContext,
            TenantConfigContext configContext,
            long sessionAge) {
        routingContext.put(CodeAuthenticationMechanism.SESSION_MAX_AGE_PARAM, sessionAge);
        routingContext.put(TenantConfigContext.class.getName(), configContext);
    }

    private String createSessionCookieValue(
            RoutingContext routingContext,
            OidcTenantConfig oidcConfig,
            AuthorizationCodeTokens tokens) {
        AuthorizationCodeTokens encryptedTokens = oidcConfig.tokenStateManager().encryptionRequired()
                && !(tokenStateManager instanceof DefaultTokenStateManager)
                        ? OidcUtils.encryptTokens(routingContext, oidcConfig, tokens)
                        : tokens;

        return tokenStateManager.createTokenState(routingContext, oidcConfig, encryptedTokens, null)
                .await().atMost(REFRESH_TIMEOUT);
    }

    private void applySessionCookies(
            RoutingContext routingContext,
            OidcTenantConfig oidcConfig,
            String cookieValue,
            long sessionAge) {
        String sessionName = OidcUtils.getSessionCookieName(oidcConfig);
        CookieSameSite sameSite = CookieSameSite.valueOf(oidcConfig.authentication().cookieSameSite().name());

        if (cookieValue.length() > OidcUtils.MAX_COOKIE_VALUE_LENGTH) {
            removeCookie(routingContext, oidcConfig, sessionName, sameSite);

            int chunkIndex = 1;
            int currentPos = 0;
            for (; currentPos < cookieValue.length(); chunkIndex++) {
                int nextPos = currentPos + OidcUtils.MAX_COOKIE_VALUE_LENGTH;
                int nextValueUpperPos = Math.min(nextPos, cookieValue.length());
                String nextValue = cookieValue.substring(currentPos, nextValueUpperPos);
                String nextName = sessionName + OidcUtils.SESSION_COOKIE_CHUNK + chunkIndex;

                ServerCookie cookie = OidcUtils.createCookie(routingContext, oidcConfig, nextName, nextValue,
                        sessionAge);
                cookie.setSameSite(sameSite);
                currentPos = nextPos;
            }

            cleanStaleChunks(routingContext, oidcConfig, sessionName, sameSite, chunkIndex);
        } else {
            ServerCookie cookie = OidcUtils.createCookie(routingContext, oidcConfig, sessionName, cookieValue,
                    sessionAge);
            cookie.setSameSite(sameSite);

            cleanStaleChunks(routingContext, oidcConfig, sessionName, sameSite, 1);
        }
    }

    private void removeCookie(
            RoutingContext routingContext,
            OidcTenantConfig oidcConfig,
            String name,
            CookieSameSite sameSite) {
        ServerCookie cookie = OidcUtils.createCookie(routingContext, oidcConfig, name, "", 0);
        cookie.setSameSite(sameSite);
    }

    private void cleanStaleChunks(
            RoutingContext routingContext,
            OidcTenantConfig oidcConfig,
            String sessionName,
            CookieSameSite sameSite,
            int startChunkIndex) {
        String chunkPrefix = sessionName + OidcUtils.SESSION_COOKIE_CHUNK;
        if (routingContext.request() != null && routingContext.request().cookies() != null) {
            for (io.vertx.core.http.Cookie requestCookie : routingContext.request().cookies()) {
                String name = requestCookie.getName();
                if (name.startsWith(chunkPrefix)) {
                    try {
                        int index = Integer.parseInt(name.substring(chunkPrefix.length()));
                        if (index >= startChunkIndex) {
                            removeCookie(routingContext, oidcConfig, name, sameSite);
                        }
                    } catch (NumberFormatException ignored) {
                        // ignore non-integer chunk names
                    }
                }
            }
        }
    }
}
