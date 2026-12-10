-- -------------------------------------------------------------------------------------------------
-- Lägger upp den första superusern i access-mappers eget namespace, utan API:et.
--
-- En superuser har resource-rättigheterna  **  (alla andra namespaces) och  access-mapper/**  (access-
-- mappers eget namespace), båda RW. Efter det här skriptet läggs alla andra rättigheter upp via API:et
-- av en superuser, även byte till en annan superuser-grupp.
--
-- Välj variant A (en AD-grupp) eller variant B (en enskild AD-användare) och fyll i variablerna.
-- Vilken AD-grupp som helst går att använda, t.ex. en testgrupp i testmiljön.
--
-- UUID:erna är förgenererade, en per rad, i stället för UUID() i en INSERT med flera rader (MariaDB
-- kan där ge samma UUID till flera rader). Körs skriptet två gånger i samma databas stoppar
-- primärnyckeln det; generera nya UUID:er om ytterligare en superuser behöver läggas upp på detta sätt.
-- -------------------------------------------------------------------------------------------------

SET @municipality_id = '2281';
SET @namespace = 'access-mapper';  -- måste vara samma som authorization.namespace

START TRANSACTION;

-- ---------- Variant A: en AD-grupp ----------------------------------------------------------------
SET @group_guid = '<AD-gruppens GUID>';

INSERT INTO access_group (id, municipality_id, namespace, group_id)
VALUES ('63e1f045-e78c-4305-af30-707748723de4', @municipality_id, @namespace, @group_guid);

INSERT INTO access_type (id, type, access_group_id)
VALUES ('09b93ac4-871f-4142-b2d5-0e408589913d', 'resource', '63e1f045-e78c-4305-af30-707748723de4');

INSERT INTO access (id, access_type_id, pattern, access_level)
VALUES ('3793a5d4-50e8-4fd0-9809-8cc0d6f8ef87', '09b93ac4-871f-4142-b2d5-0e408589913d', '**', 'RW'),
       ('c65d7014-f9e1-4817-a69e-0ed790b88788', '09b93ac4-871f-4142-b2d5-0e408589913d', CONCAT(@namespace, '/**'), 'RW');

-- ---------- Variant B: en enskild AD-användare (avkommentera och kommentera bort variant A) -------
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
