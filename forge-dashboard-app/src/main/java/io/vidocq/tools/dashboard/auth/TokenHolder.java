package io.vidocq.tools.dashboard.auth;

/** Where the user's token lives: their HTTP session. A refresh replaces it there. */
public interface TokenHolder {

    /** Null when the session has none. */
    UserToken get();

    /** Null removes it. */
    void set(UserToken token);
}
