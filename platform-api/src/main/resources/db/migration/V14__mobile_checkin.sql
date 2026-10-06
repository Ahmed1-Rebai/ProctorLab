-- The check-in on the candidate's phone: the Secure Client shows a QR code and a short code; the phone that opens it gets
-- a token for this attempt's check-in, takes the photos, and the server checks each one (see the verification module).

create table checkin_pairings (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    user_id         varchar(64)  not null,
    claims          jsonb        not null,            -- the candidate's identity, copied into the phone's token
    token_hash      varchar(64)  not null unique,     -- SHA-256 of the secret in the QR code
    code_hash       varchar(64)  not null unique,     -- SHA-256 of the 8-character code typed on the phone
    expires_at      timestamptz  not null,
    created_at      timestamptz  not null,
    paired_at       timestamptz,                      -- when a phone opened it (it can be opened once)
    user_agent      varchar(300),
    finished_at     timestamptz                       -- when the phone said it was done
);
create index checkin_pairings_attempt_idx on checkin_pairings (attempt_id);

-- One row per check of the attempt's check-in: what was checked, the verdict, the problems to fix, the photos.
create table checkin_checks (
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    kind            varchar(20)  not null check (kind in ('SELFIE', 'DOCUMENT', 'ROOM_NORTH', 'ROOM_EAST', 'ROOM_SOUTH',
                                                         'ROOM_WEST', 'ROOM_DESK', 'DESK_FACE')),
    institution_id  varchar(64)  not null references institutions (id),
    status          varchar(10)  not null check (status in ('PASSED', 'FAILED', 'REVIEW')),
    score           double precision,                 -- the face similarity, where faces are compared
    issues          jsonb        not null default '[]',
    details         jsonb        not null default '{}', -- e.g. the document type, the compass heading, the photo's fingerprint
    evidence_ids    uuid[]       not null default '{}',
    embedding       real[],                           -- the selfie's face description (SELFIE only): what later photos are compared with
    tries           integer      not null default 1,
    checked_at      timestamptz  not null,
    primary key (attempt_id, kind)
);

alter table evidence drop constraint evidence_purpose_check;
alter table evidence add constraint evidence_purpose_check
    check (purpose in ('EVENT', 'SELFIE', 'ID_CARD', 'LIVENESS', 'DOCUMENT', 'ROOM', 'DESK_FACE'));

-- The check-in's photos may now come from the phone: the old columns are filled when there are photos to show.
alter table checkins alter column selfie_evidence_id drop not null;
alter table checkins alter column id_evidence_id drop not null;
-- AUTOMATIC when the system started the exam because every check passed (reviewed_by stays empty).
alter table checkins add column decided_by varchar(10) not null default 'PROCTOR' check (decided_by in ('PROCTOR', 'AUTOMATIC'));
