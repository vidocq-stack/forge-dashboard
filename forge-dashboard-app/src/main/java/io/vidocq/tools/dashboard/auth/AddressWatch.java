package io.vidocq.tools.dashboard.auth;

import io.vidocq.tools.dashboard.domain.ClientAddress;
import io.vidocq.tools.dashboard.domain.TrustedProxies;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;

/**
 * Tells the address log where a signed-in person comes from: at the login, then at the first request of a session
 * whose address changed and, for an address that does not, now and then (a session stays open for days, and the log
 * says until when an address served). The session remembers what it last told, so that most requests cost nothing.
 * A log that cannot be written never stops a request. An address is personal data: it is in no message here.
 */
@ApplicationScoped
public class AddressWatch {

    private static final System.Logger LOG = System.getLogger(AddressWatch.class.getName());

    /** What this session last told the log. */
    private record Told(String network, Instant at) implements Serializable {
    }

    static final String ATTR = "dashboard.address";

    @Inject
    LoginAddresses log;

    @Inject
    TrustedProxies proxies;

    @Inject
    Clock clock;

    AddressWatch() {
    }

    AddressWatch(LoginAddresses log, TrustedProxies proxies, Clock clock) {
        this.log = log;
        this.proxies = proxies;
        this.clock = clock;
    }

    /** The person just signed in on {@code session}. */
    public void atLogin(HttpServletRequest request, HttpSession session, DashboardUser user) {
        tell(request, session, user);
    }

    /** A request of a signed-in session: the log is told when its address changed, or after the refresh delay. */
    public void onRequest(HttpServletRequest request, HttpSession session, DashboardUser user) {
        String address = address(request);
        if (session.getAttribute(ATTR) instanceof Told told && told.network().equals(ClientAddress.network(address))
                && told.at().plus(LoginAddresses.REFRESH).isAfter(clock.instant())) {
            return;
        }
        tell(address, session, user);
    }

    private void tell(HttpServletRequest request, HttpSession session, DashboardUser user) {
        tell(address(request), session, user);
    }

    private void tell(String address, HttpSession session, DashboardUser user) {
        Instant now = clock.instant();
        try {
            log.seen(user.login(), address, now);
            session.setAttribute(ATTR, new Told(ClientAddress.network(address), now));
        } catch (RuntimeException e) {
            // the class only: the message of a database error can quote the row, address included
            LOG.log(System.Logger.Level.WARNING, "The address log could not be written (" + e.getClass().getSimpleName()
                    + ")");
        }
    }

    private String address(HttpServletRequest request) {
        return ClientAddress.resolve(request.getRemoteAddr(),
                Collections.list(request.getHeaders("X-Forwarded-For")), request.getHeader("X-Real-IP"), proxies);
    }
}
