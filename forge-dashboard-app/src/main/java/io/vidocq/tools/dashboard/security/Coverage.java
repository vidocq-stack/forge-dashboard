package io.vidocq.tools.dashboard.security;

/** The share fixed over a whole set of components: what no scan covered counts as not fixed. */
public final class Coverage {

    private Coverage() {
    }

    /**
     * The fixed share of the findings, scaled by the share of the components scanned: two components of seven, all
     * fixed, make 29 %. Scanned without a finding counts as all fixed. 100 only when every component is scanned and
     * every finding fixed. {@code null} when the number of components is not known, or is zero.
     */
    public static Integer fixedPercent(int fixed, int findings, int scanned, Integer total) {
        if (total == null || total == 0) {
            return null;
        }
        double found = findings == 0 ? 1 : (double) fixed / findings;
        int percent = Counts.round(100.0 * found * scanned / total);
        boolean complete = fixed == findings && scanned == total;
        return percent == 100 && !complete ? 99 : percent;
    }
}
