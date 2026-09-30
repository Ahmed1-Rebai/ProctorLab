-- Week 6: photos taken by the Secure Client when the camera sees a problem. The photo itself is in
-- the object storage (deleted after the retention period); this table records where.

create table evidence (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    object_key      varchar(300) not null unique,
    content_type    varchar(50)  not null,
    size_bytes      integer      not null,
    created_at      timestamptz  not null
);
create index evidence_attempt_idx on evidence (attempt_id);

alter table proctoring_events add column evidence_id uuid references evidence (id) on delete set null;
