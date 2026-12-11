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

    /** Posts {@code body} on pull request {@code number} of {@code org/repo} as the holder's user. */
    public Outcome comment(TokenHolder holder, String org, String repo, int number, String body) {
        String accessToken = accessToken(holder);
        if (accessToken == null) {
            return Outcome.SIGN_IN_AGAIN;
        }
        int status;
        try {
            status = api.post(accessToken, org, repo, number, body);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Comment on " + org + "/" + repo + "#" + number + " failed: "
                    + e.getMessage());
            return Outcome.FAILED;
        }
        return switch (status) {
            case 200, 201 -> Outcome.POSTED;
            case 401 -> Outcome.SIGN_IN_AGAIN;
            case 403, 404, 423 -> Outcome.FORBIDDEN;
            default -> {
                LOG.log(System.Logger.Level.WARNING, "Comment on " + org + "/" + repo + "#" + number
                        + ": CodeFloe answered " + status);
                yield Outcome.FAILED;
            }
        };
    }

    /**
     * The holder's access token, refreshed when it is about to expire; null when there is none to be had. A refresh
     * token works once: the callers hold the Vaadin session's lock, so one refresh at a time per session.
     */
    private String accessToken(TokenHolder holder) {
        UserToken token = holder.get();
        Instant now = clock.instant();
        if (token == null) {
            return null;
        }
        if (token.fresh(now)) {
            return token.accessToken();
        }
        if (token.refreshToken() == null) {
            holder.set(null);
            return null;
        }
        try {
            UserToken next = UserToken.of(tokens.refresh(token.refreshToken()), now);
            holder.set(next);
            return next == null ? null : next.accessToken();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.INFO, "Token refresh refused: " + e.getMessage());
            holder.set(null);
            return null;
        }
    }
}
