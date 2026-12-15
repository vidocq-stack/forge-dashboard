package io.vidocq.tools.dashboard.roadmap;

/**
 * Two sources that disagree (milestones, tags, the release plan of the roadmap file): something to correct in the
 * tickets or in the file.
 *
 * @param version     the version or milestone title
 * @param milestoneId the milestone, {@code 0} for a row of the plan that has none
 * @param detail      what makes it worth saying: a date, a count; {@code ""} for none
 */
public record RoadmapWarning(Kind kind, String version, int milestoneId, String detail) {

    public enum Kind {
        /** A tag says it is released, its milestone is still open. */
        RELEASED_MILESTONE_OPEN,
        /** A tag says it is released, its milestone still counts open issues. */
        RELEASED_WITH_OPEN_ISSUES,
        /** Its milestone is closed, no tag says it was released. */
        CLOSED_NOT_RELEASED,
        /** Its milestone is closed, with open issues in it. */
        CLOSED_WITH_OPEN_ISSUES,
        /** Past its due date, with open issues. */
        OVERDUE,
        /** A milestone that the release plan does not list. */
        NOT_IN_PLAN,
        /** A version of the release plan with no milestone. */
        PLAN_WITHOUT_MILESTONE,
        /** The plan says released, no tag says so. */
        PLAN_SAYS_RELEASED,
        /** A tag says released, the plan still gives an estimate. */
        PLAN_NOT_MARKED_RELEASED
    }
}
