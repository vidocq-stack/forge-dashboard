-- When a pull request was merged or given up, for the stats of the pull requests closed without a merge. Filled as
-- the commits loop reads the pull requests again; a row older than that stays null.
ALTER TABLE pr_stat ADD COLUMN closed_at TIMESTAMPTZ;
CREATE INDEX pr_stat_closed ON pr_stat (closed_at);
