-- A workspace whose container was lost (out of memory, the process died, removed by hand) is started again from the
-- latest autosave. This counts how many times, so one that keeps dying is given up on.
alter table workspaces add column restores integer not null default 0;
