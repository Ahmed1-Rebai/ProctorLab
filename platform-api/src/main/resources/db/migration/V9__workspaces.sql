-- Week 10: one workspace (an IDE container) per attempt, and the runs of the candidates' code.

create table workspaces (
    id                  uuid         primary key,                -- also the name the gateway reaches it by: ws-<id>
    institution_id      varchar(64)  not null references institutions (id),
    environment_id      uuid         not null references environments (id) on delete restrict,
    image               varchar(300) not null,
    attempt_id          uuid         unique references attempts (id),   -- null while pre-warmed
    status              varchar(20)  not null check (status in ('PROVISIONING', 'WARM', 'READY', 'FREEZING', 'FROZEN', 'FAILED', 'REMOVED')),
    error               text,
    created_at          timestamptz  not null,
    assigned_at         timestamptz,
    ready_at            timestamptz,
    frozen_at           timestamptz,
    snapshot_key        varchar(300),                            -- the latest autosave, then the final archive
    snapshot_bytes      bigint,
    snapshot_at         timestamptz,
    snapshot_requested_at timestamptz,
    freeze_attempts     integer      not null default 0,
    check (status not in ('READY', 'FREEZING', 'FROZEN') or attempt_id is not null)
);
create index workspaces_status_idx on workspaces (status);
create index workspaces_warm_idx on workspaces (institution_id, image) where status = 'WARM' and attempt_id is null;

-- Code runs: each takes a slot of the shared pool for as long as it executes.
create table workspace_runs (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    workspace_id    uuid         not null references workspaces (id) on delete cascade,
    kind            varchar(10)  not null check (kind in ('RUN', 'TEST')),
    status          varchar(20)  not null check (status in ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'OUT_OF_MEMORY', 'ERROR')),
    exit_code       integer,
    output          text         not null default '',
    truncated       boolean      not null default false,
    error           text,
    queued_at       timestamptz  not null,
    started_at      timestamptz,
    finished_at     timestamptz
);
create index workspace_runs_attempt_idx on workspace_runs (attempt_id, queued_at desc);
create index workspace_runs_open_idx on workspace_runs (status) where status in ('QUEUED', 'RUNNING');

-- A session whose workspaces were pre-warmed (by a teacher, or automatically before it starts).
create table workspace_prewarms (
    session_id      uuid         primary key references exam_sessions (id) on delete cascade,
    institution_id  varchar(64)  not null references institutions (id),
    requested       integer      not null,
    created         integer      not null,
    automatic       boolean      not null,
    requested_at    timestamptz  not null
);
