

/** The tasks a Vikunja widget shows: its project, its due range ("all", "overdue", "today", "week") and its limit. */
export function vikunjaShown(tasks, o, now = Date.now()) {
  const project = String(o.project || '').trim().toLowerCase();
  const end = new Date(now); end.setHours(24, 0, 0, 0);
  const until = { overdue: now, today: +end, week: now + 7 * 86_400_000 }[o.due];
  const limit = Math.max(1, Math.min(100, Math.round(+o.limit) || 20));
  return (tasks || []).filter((k) => (!project || (k.project || '').toLowerCase() === project || String(k.projectId) === project)
    && (until === undefined || (k.due != null && k.due < until))).slice(0, limit);
}

