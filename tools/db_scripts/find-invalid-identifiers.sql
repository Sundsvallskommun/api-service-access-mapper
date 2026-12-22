-- -------------------------------------------------------------------------------------------------
-- Finds access groups and access users whose groupId or userId the API no longer accepts: missing, or
-- with other characters than printable ASCII except space. Run it before deploying version 2.3.
--
-- The entries keep working in lookups, but can not be updated through the API (PUT gives 400) unless the
-- id is changed as well. This applies whatever authorization.mode is. The script changes nothing.
-- -------------------------------------------------------------------------------------------------

SELECT 'access_group' AS entry, id, municipality_id, namespace, CONCAT('[', group_id, ']') AS invalid_id
FROM access_group
WHERE group_id IS NULL OR group_id = '' OR group_id REGEXP '[^!-~]'
UNION ALL
SELECT 'access_user', id, municipality_id, namespace, CONCAT('[', user_id, ']')
FROM access_user
WHERE user_id IS NULL OR user_id = '' OR user_id REGEXP '[^!-~]'
ORDER BY entry, municipality_id, namespace;
