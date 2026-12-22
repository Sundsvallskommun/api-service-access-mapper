-- Namespace NAMESPACE-1: the entries being administered
INSERT INTO access_user (id, municipality_id, namespace, user_id, origin)
VALUES ('33333333-3333-3333-3333-333333333333', '2281', 'NAMESPACE-1', 'joe01doe', 'MANUAL'),
       ('44444444-4444-4444-4444-444444444444', '2281', 'NAMESPACE-1', 'admin01', 'MANUAL'),
       ('55555555-5555-5555-5555-555555555555', '2281', 'NAMESPACE-2', 'ann01doe', 'MANUAL');

INSERT INTO access_type (id, type, access_user_id)
VALUES ('at-001', 'label', '33333333-3333-3333-3333-333333333333'),
       ('at-002', 'label', '44444444-4444-4444-4444-444444444444'),
       ('at-003', 'label', '55555555-5555-5555-5555-555555555555');

-- access-mapper's own namespace: the rights
--   admin01 (AD user): may change the users and read the groups of NAMESPACE-1
--   AD group 99999999-...: superusers
INSERT INTO access_user (id, municipality_id, namespace, user_id, origin)
VALUES ('66666666-6666-6666-6666-666666666666', '2281', 'ACCESS_MAPPER', 'admin01', 'MANUAL');

INSERT INTO access_group (id, municipality_id, namespace, group_id)
VALUES ('77777777-7777-7777-7777-777777777777', '2281', 'ACCESS_MAPPER', '99999999-9999-9999-9999-999999999999');

INSERT INTO access_type (id, type, access_user_id, access_group_id)
VALUES ('at-004', 'resource', '66666666-6666-6666-6666-666666666666', NULL),
       ('at-005', 'resource', NULL, '77777777-7777-7777-7777-777777777777');

INSERT INTO access (id, access_type_id, pattern, access_level)
VALUES ('acc-001', 'at-001', 'FA/**', 'R'),
       ('acc-002', 'at-002', 'FA/**', 'RW'),
       ('acc-003', 'at-003', 'FB/**', 'R'),
       ('acc-004', 'at-004', 'NAMESPACE-1/user/**', 'RW'),
       ('acc-005', 'at-004', 'NAMESPACE-1/group/**', 'R'),
       ('acc-006', 'at-005', '**', 'RW'),
       ('acc-007', 'at-005', 'ACCESS_MAPPER/**', 'RW');

-- The clients (calling systems)
--   DOMAIN/portal: may call on behalf of users everywhere
--   DOMAIN/limited: may only read joe... of NAMESPACE-1 on behalf of users, though it may change all of it itself
--   DOMAIN/loader: may change the users of NAMESPACE-1 itself, but not call on behalf of users
INSERT INTO access_user (id, municipality_id, namespace, user_id, origin)
VALUES ('aaaaaaaa-0000-0000-0000-000000000001', '2281', 'ACCESS_MAPPER', 'client:DOMAIN/portal', 'MANUAL'),
       ('aaaaaaaa-0000-0000-0000-000000000002', '2281', 'ACCESS_MAPPER', 'client:DOMAIN/limited', 'MANUAL'),
       ('aaaaaaaa-0000-0000-0000-000000000003', '2281', 'ACCESS_MAPPER', 'client:DOMAIN/loader', 'MANUAL');

INSERT INTO access_type (id, type, access_user_id)
VALUES ('at-006', 'delegate', 'aaaaaaaa-0000-0000-0000-000000000001'),
       ('at-007', 'delegate', 'aaaaaaaa-0000-0000-0000-000000000002'),
       ('at-008', 'resource', 'aaaaaaaa-0000-0000-0000-000000000002'),
       ('at-009', 'resource', 'aaaaaaaa-0000-0000-0000-000000000003');

INSERT INTO access (id, access_type_id, pattern, access_level)
VALUES ('acc-008', 'at-006', '**', 'RW'),
       ('acc-009', 'at-006', 'ACCESS_MAPPER/**', 'RW'),
       ('acc-010', 'at-007', 'NAMESPACE-1/user/joe*', 'R'),
       ('acc-011', 'at-008', 'NAMESPACE-1/**', 'RW'),
       ('acc-012', 'at-009', 'NAMESPACE-1/user/**', 'RW');
