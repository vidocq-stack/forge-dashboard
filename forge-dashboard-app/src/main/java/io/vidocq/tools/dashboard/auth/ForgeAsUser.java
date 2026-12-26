package io.vidocq.tools.dashboard.auth;

import java.time.Clock;
import java.time.Instant;

/**
 * What the dashboard does on CodeFloe as the signed-in user: post a comment with their own token, refreshed first
 * when it is about to expire. Every read goes on with the service token; this is the only write a user makes.
 */
public final class ForgeAsUser {

    private static final System.Logger LOG = System.getLogger(ForgeAsUser.class.getName());

    /** What became of a comment. */
    public enum Outcome {
        /** CodeFloe has it. */
        POSTED,
        /** No usable token: the session predates it, its refresh failed, or CodeFloe rejected it. */
        SIGN_IN_AGAIN,
        /** The user may not comment there (no write access, or the pull request is gone). */
        FORBIDDEN,
        /** CodeFloe could not be reached, or answered something else. */
        FAILED
    }

    private final TokenEndpoint tokens;
    private final CommentApi api;
    private final Clock clock;

    public ForgeAsUser(TokenEndpoint tokens, CommentApi api, Clock clock) {
        this.tokens = tokens;
        this.api = api;
        this.clock = clock;
    }

    /**
     * Posts {@code body} on pull request {@code number} of {@code org/repo} as the holder's user. A token CodeFloe
     * turns down although it looked fresh (revoked, or a clock apart) is refreshed once and the comment sent again.
     */
    public Outcome comment(TokenHolder holder, String org, String repo, int number, String body) {
        Access access = accessToken(holder);
        if (access.token() == null) {
            return Outcome.SIGN_IN_AGAIN;
        }
        String where = org + "/" + repo + "#" + number;
        int status;
        try {
            status = api.post(access.token(), org, repo, number, body);
            if (status == 401 && !access.renewed()) {
                LOG.log(System.Logger.Level.INFO, "Comment on " + where + ": CodeFloe rejected the access token, "
                        + "refreshing it once");
                String renewed = refresh(holder, holder.get(), clock.instant());
                if (renewed == null) {
                    return Outcome.SIGN_IN_AGAIN;
                }
                status = api.post(renewed, org, repo, number, body);
            }
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Comment on " + where + " failed: " + e.getMessage());
            return Outcome.FAILED;
        }
        return switch (status) {
            case 200, 201 -> Outcome.POSTED;
            case 401 -> {
                LOG.log(System.Logger.Level.WARNING, "Comment on " + where + ": CodeFloe rejected a fresh token, "
                        + "sign in again");
                holder.set(null);
                yield Outcome.SIGN_IN_AGAIN;
            }
            case 403, 404, 423 -> Outcome.FORBIDDEN;
            default -> {
                LOG.log(System.Logger.Level.WARNING, "Comment on " + where + ": CodeFloe answered " + status);
                yield Outcome.FAILED;
            }
        };
    }

    /** An access token, and whether it was just renewed by this call. */
    private record Access(String token, boolean renewed) {
    }

    /**
     * The holder's access token, refreshed when it is about to expire; none when there is none to be had. A refresh
     * token works once: the callers hold the Vaadin session's lock, so one refresh at a time per session.
     */
    private Access accessToken(TokenHolder holder) {
        UserToken token = holder.get();
        Instant now = clock.instant();
        if (token == null) {
            LOG.log(System.Logger.Level.INFO, "No CodeFloe token in the session: sign in again");
            return new Access(null, false);
        }
        if (token.fresh(now)) {
            return new Access(token.accessToken(), false);
        }
        return new Access(refresh(holder, token, now), true);
    }

    /** Spends the holder's refresh token; the new token replaces the old one. Null, and no token left, on failure. */
    private String refresh(TokenHolder holder, UserToken token, Instant now) {
        if (token == null || token.refreshToken() == null) {
            LOG.log(System.Logger.Level.INFO, "No refresh token in the session: sign in again");
            holder.set(null);
            return null;
        }
        try {
            UserToken next = UserToken.of(tokens.refresh(token.refreshToken()), now);
            holder.set(next);
            if (next == null) {
                LOG.log(System.Logger.Level.WARNING, "Token refresh answered no access token: sign in again");
                return null;
            }
            LOG.log(System.Logger.Level.INFO, "Token refreshed, valid until " + next.expiresAt()
                    + (next.refreshToken() == null ? ", no new refresh token" : ""));
            return next.accessToken();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Token refresh refused: " + e.getMessage());
            holder.set(null);
            return null;
        }
    }
}
