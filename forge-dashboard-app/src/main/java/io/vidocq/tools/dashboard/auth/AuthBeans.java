package io.vidocq.tools.dashboard.auth;

import io.vidocq.microprofile.cervantes.api.JwtValidator;
import io.vidocq.tools.dashboard.domain.TrustedProxies;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The OIDC client from MicroProfile Config: {@code OIDC_CLIENT_ID}, {@code OIDC_CLIENT_SECRET},
 * {@code DASHBOARD_PUBLIC_URL} (required, the application does not start without them), {@code
 * DASHBOARD_ALLOWED_GROUPS}, {@code DASHBOARD_ADMIN_GROUPS} and {@code DASHBOARD_TRUSTED_PROXIES}. The issuer is the one Cervantes checks.
 */
@ApplicationScoped
public class AuthBeans {

    @Inject
    @ConfigProperty(name = "mp.jwt.verify.issuer")
    String issuer;

    @Inject
    @ConfigProperty(name = "OIDC_CLIENT_ID")
    String clientId;

    @Inject
    @ConfigProperty(name = "OIDC_CLIENT_SECRET")
    String clientSecret;

    @Inject
    @ConfigProperty(name = "DASHBOARD_PUBLIC_URL")
    String publicUrl;

    @Inject
    @ConfigProperty(name = "DASHBOARD_ALLOWED_GROUPS", defaultValue = "Vidocq:owners,Vidocq:devs")
    String allowedGroups;

    @Inject
    @ConfigProperty(name = "DASHBOARD_ADMIN_GROUPS", defaultValue = "Vidocq:owners")
    String adminGroups;

    /**
     * The reverse proxies whose {@code X-Forwarded-For} is believed. The default is every private range: the
     * application publishes no port, only the containers of its networks reach it (the proxy among them). Where it
     * is reachable from a private network that is not the proxy's, name the proxy alone.
     */
    @Inject
    @ConfigProperty(name = "DASHBOARD_TRUSTED_PROXIES",
            defaultValue = "127.0.0.0/8,::1/128,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,fc00::/7")
    String trustedProxies;

    @Inject
    Instance<JwtValidator> validator;

    @Produces
    @Singleton
    TrustedProxies trustedProxies() {
        return TrustedProxies.parse(trustedProxies);
    }

    @Produces
    @Singleton
    OidcSettings settings() {
        return new OidcSettings(URI.create(issuer.strip()), clientId.strip(), clientSecret.strip(),
                URI.create(publicUrl.strip()), csv(allowedGroups), csv(adminGroups));
    }

    @Produces
    @Singleton
    CallbackHandler callbackHandler() {
        OidcSettings s = settings();
        return new CallbackHandler(s, new HttpTokenEndpoint(s), new CervantesIdTokenVerifier(validator.get()));
    }

    /** The writes a user makes on CodeFloe, with their own token: the /merge of the « Merge » button. */
    @Produces
    @Singleton
    ForgeAsUser forgeAsUser(Clock clock) {
        OidcSettings s = settings();
        return new ForgeAsUser(new HttpTokenEndpoint(s), new HttpCommentApi(s), clock);
    }

    static Set<String> csv(String value) {
        return Arrays.stream(value.split(",")).map(String::strip).filter(g -> !g.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
