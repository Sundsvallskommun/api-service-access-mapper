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
VALUES ('66666666-6666-6666-6666-666666666666', '2281', 'access-mapper', 'admin01', 'MANUAL');

INSERT INTO access_group (id, municipality_id, namespace, group_id)
VALUES ('77777777-7777-7777-7777-777777777777', '2281', 'access-mapper', '99999999-9999-9999-9999-999999999999');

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
       ('acc-007', 'at-005', 'access-mapper/**', 'RW');
