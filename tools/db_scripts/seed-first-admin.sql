-- -------------------------------------------------------------------------------------------------
-- Adds the first superuser to access-mapper's own namespace, without the API.
--
-- A superuser has the resource rights  **  (every other namespace) and  ACCESS_MAPPER/**  (access-mapper's
-- own namespace), both RW. After this script, all other rights are added through the API by a superuser,
-- including a switch to another superuser group.
--
-- The client (calling system) the superusers use gets the delegate right  ACCESS_MAPPER/**  RW, so that it may
-- call on their behalf (X-Sent-By) in access-mapper's own namespace. Without it the superusers can not
-- administer anything when authorization.mode is ENFORCE. Delegate rights for other namespaces are added
-- through the API.
--
-- Fill in the client, choose variant A (an AD group) or variant B (a single AD user) and fill in its
-- variable. Any AD group will do, e.g. a test group in the test environment.
--
-- The UUIDs are pre-generated, one per row, instead of UUID() in a multi-row INSERT (MariaDB may give
-- several rows the same UUID there). Running the script twice in the same database is stopped by the
-- primary key; generate new UUIDs if another superuser has to be added this way.
-- -------------------------------------------------------------------------------------------------

SET @municipality_id = '2281';
SET @namespace = 'ACCESS_MAPPER';  -- must be the same as authorization.namespace

-- The id of the client the superusers use: the value of the claim authorization.client.id-claim, unchanged
SET @client_id = '<id of the client>';

START TRANSACTION;

-- ---------- The client the superusers use ---------------------------------------------------------
INSERT INTO access_user (id, municipality_id, namespace, user_id, origin)
VALUES ('23bbbb6c-3111-4f50-be1e-d05a654d621d', @municipality_id, @namespace, CONCAT('client:', @client_id), 'MANUAL');

INSERT INTO access_type (id, type, access_user_id)
VALUES ('f5be0146-ff72-4f17-85ee-721c9dcf9d6a', 'delegate', '23bbbb6c-3111-4f50-be1e-d05a654d621d');

INSERT INTO access (id, access_type_id, pattern, access_level)
VALUES ('2e67e32e-569d-46f5-8243-fbc9d9f9c973', 'f5be0146-ff72-4f17-85ee-721c9dcf9d6a', CONCAT(@namespace, '/**'), 'RW');

-- ---------- Variant A: an AD group ----------------------------------------------------------------
SET @group_guid = '<GUID of the AD group>';

INSERT INTO access_group (id, municipality_id, namespace, group_id)
VALUES ('63e1f045-e78c-4305-af30-707748723de4', @municipality_id, @namespace, @group_guid);

INSERT INTO access_type (id, type, access_group_id)
VALUES ('09b93ac4-871f-4142-b2d5-0e408589913d', 'resource', '63e1f045-e78c-4305-af30-707748723de4');

INSERT INTO access (id, access_type_id, pattern, access_level)
VALUES ('3793a5d4-50e8-4fd0-9809-8cc0d6f8ef87', '09b93ac4-871f-4142-b2d5-0e408589913d', '**', 'RW'),
       ('c65d7014-f9e1-4817-a69e-0ed790b88788', '09b93ac4-871f-4142-b2d5-0e408589913d', CONCAT(@namespace, '/**'), 'RW');

-- ---------- Variant B: a single AD user (uncomment, and comment out variant A) --------------------
-- SET @ad_account = '<adAccount>';
--
-- INSERT INTO access_user (id, municipality_id, namespace, user_id, origin)
-- VALUES ('0e86f5b3-621b-4b91-a0df-1b4c25190124', @municipality_id, @namespace, @ad_account, 'MANUAL');
--
-- INSERT INTO access_type (id, type, access_user_id)
-- VALUES ('d1933956-ac96-4c00-bf5e-9b9370acc37a', 'resource', '0e86f5b3-621b-4b91-a0df-1b4c25190124');
--
-- INSERT INTO access (id, access_type_id, pattern, access_level)
-- VALUES ('2a632a0f-4e92-4500-95f0-3f9dedca191a', 'd1933956-ac96-4c00-bf5e-9b9370acc37a', '**', 'RW'),
--        ('e3609f42-59e8-4b84-9e35-ca010f30ea35', 'd1933956-ac96-4c00-bf5e-9b9370acc37a', CONCAT(@namespace, '/**'), 'RW');

COMMIT;
