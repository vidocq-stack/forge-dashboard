package io.vidocq.tools.dashboard.forge;

import java.time.Instant;

/**
 * A task of Forgejo Actions: one job of a workflow run, as {@code /repos/{owner}/{repo}/actions/tasks} lists them.
 *
 * @param headBranch the branch the run is for ({@code main}), {@code #981} for a pull request
 * @param status     {@code success}, {@code failure}, {@code cancelled}, {@code skipped}, {@code running},
 *                   {@code waiting}, {@code blocked}…
 * @param started    when the job started; its creation when Forgejo gives none
 * @param updated    its last change: its end once it is over
 */
public record ForgeTask(long id, String name, String headBranch, String headSha, long runNumber, String event,
                        String status, String workflowId, Instant created, Instant started, Instant updated) {

    /** Whether the job still runs or waits to. */
    public boolean active() {
        return "running".equals(status) || "waiting".equals(status) || "blocked".equals(status);
    }
}
