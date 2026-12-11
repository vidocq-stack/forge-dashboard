package io.vidocq.tools.dashboard.auth;

/** Posts a comment on an issue or a pull request of CodeFloe with a user's access token; answers the HTTP status. */
@FunctionalInterface
public interface CommentApi {

    int post(String accessToken, String org, String repo, int number, String body);
}
