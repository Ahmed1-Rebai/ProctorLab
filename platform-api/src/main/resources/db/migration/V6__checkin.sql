-- Week 7: Secure Client exams begin with a check-in (consent, selfie, ID photo, gaze calibration)
-- that a proctor approves. The exam time only starts then.

alter table attempts drop constraint attempts_status_check;
alter table attempts add constraint attempts_status_check
    check (status in ('CHECKING_IN', 'IN_PROGRESS', 'SUBMITTED', 'TERMINATED'));
-- Set when the exam itself starts (after the check-in, for the Secure Client).
alter table attempts alter column started_at drop not null;
alter table attempts alter column deadline drop not null;
alter table attempts add column created_at timestamptz;
update attempts set created_at = started_at;
alter table attempts alter column created_at set not null;

-- What a photo is for: an event, or the check-in.
alter table evidence add column purpose varchar(20) not null default 'EVENT'
    check (purpose in ('EVENT', 'SELFIE', 'ID_CARD'));

create table checkins (
    attempt_id          uuid         primary key references attempts (id) on delete cascade,
    institution_id      varchar(64)  not null references institutions (id),
    status              varchar(20)  not null check (status in ('PENDING', 'APPROVED', 'REJECTED')),
    consent_version     varchar(20)  not null,
    consented_at        timestamptz  not null,
    selfie_evidence_id  uuid         not null references evidence (id),
    id_evidence_id      uuid         not null references evidence (id),
    calibration         jsonb        not null,   -- where the candidate looks at the centre and corners of the screen
    submitted_at        timestamptz  not null,
    reviewed_by         varchar(64)  references users (id),
    reviewed_at         timestamptz,
    reject_reason       varchar(500)
);
