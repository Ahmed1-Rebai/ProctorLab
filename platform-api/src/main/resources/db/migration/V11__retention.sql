-- Week 12: photos are deleted after the retention period (the evidence purge job), including the
-- ones of a check-in, which then simply have no photo any more.

alter table checkins alter column selfie_evidence_id drop not null;
alter table checkins alter column id_evidence_id drop not null;
alter table checkins drop constraint checkins_selfie_evidence_id_fkey;
alter table checkins drop constraint checkins_id_evidence_id_fkey;
alter table checkins add constraint checkins_selfie_evidence_id_fkey foreign key (selfie_evidence_id) references evidence (id) on delete set null;
alter table checkins add constraint checkins_id_evidence_id_fkey foreign key (id_evidence_id) references evidence (id) on delete set null;
