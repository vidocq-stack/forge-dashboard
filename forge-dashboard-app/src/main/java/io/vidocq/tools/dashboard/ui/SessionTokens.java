package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.WrappedSession;
import io.vidocq.tools.dashboard.auth.TokenHolder;
import io.vidocq.tools.dashboard.auth.UserToken;

/** The signed-in user's CodeFloe token, in the HTTP session of the current Vaadin request (the login callback puts it). */
final class SessionTokens implements TokenHolder {

    private final WrappedSession session;

    private SessionTokens(WrappedSession session) {
        this.session = session;
    }

    /** The current session's; without a session, a holder that has no token. */
    static TokenHolder current() {
        VaadinSession vaadin = VaadinSession.getCurrent();
        return new SessionTokens(vaadin == null ? null : vaadin.getSession());
    }

    @Override
    public UserToken get() {
        return session != null && session.getAttribute(UserToken.ATTR) instanceof UserToken token ? token : null;
    }

    @Override
    public void set(UserToken token) {
        if (session == null) {
            return;
        }
        if (token == null) {
            session.removeAttribute(UserToken.ATTR);
        } else {
            session.setAttribute(UserToken.ATTR, token);
        }
    }
}
