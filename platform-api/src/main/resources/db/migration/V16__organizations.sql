-- Organizations that sign up by themselves: what kind they are (the wording of the app follows it), where, who owns and pays
-- for it, and how it pays. Those an administrator created in Keycloak (the existing ones) are billed under a contract.
alter table institutions
    add column type          varchar(20)  not null default 'UNIVERSITY'
        check (type in ('UNIVERSITY', 'COMPANY', 'CERTIFICATION', 'TRAINER')),
    add column country       varchar(2)   not null default 'TN',
    add column billing_email varchar(254),
    add column owner_id      varchar(64),
    add column plan          varchar(20)  not null default 'CONTRACT'
        check (plan in ('CONTRACT', 'PAY_PER_SESSION'));
