-- -------------------------------------------------------------------------------------------------
-- Adds the first superuser to access-mapper's own namespace, without the API.
--
-- A superuser has the resource rights  **  (every other namespace) and  ACCESS_MAPPER/**  (access-mapper's
-- own namespace), both RW. After this script, all other rights are added through the API by a superuser,
-- including a switch to another superuser group.
--
-- Choose variant A (an AD group) or variant B (a single AD user) and fill in the variables.
-- Any AD group will do, e.g. a test group in the test environment.
--
-- The UUIDs are pre-generated, one per row, instead of UUID() in a multi-row INSERT (MariaDB may give
-- several rows the same UUID there). Running the script twice in the same database is stopped by the
-- primary key; generate new UUIDs if another superuser has to be added this way.
-- -------------------------------------------------------------------------------------------------

SET @municipality_id = '2281';
SET @namespace = 'ACCESS_MAPPER';  -- must be the same as authorization.namespace

START TRANSACTION;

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
