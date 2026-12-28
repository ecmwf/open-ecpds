#menu "ECpdsBase"
#name "getOperationalTransferMethods"
#group "select"
#timeout "5"
#prompt "search;Part of the name, module or comment (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT M.TME_NAME,M.ECM_NAME,M.TME_ACTIVE,M.TME_RESTRICT,M.TME_RESOLVE,M.TME_COMMENT,
  (SELECT COUNT(*) FROM HOST H WHERE H.TME_NAME=M.TME_NAME) AS HOSTS
FROM TRANSFER_METHOD M
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(M.TME_NAME))>0 OR LOCATE(LOWER(:search),LOWER(M.ECM_NAME))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(M.TME_COMMENT,'')))>0)
  AND (:enabled<0 OR M.TME_ACTIVE=:enabled)
ORDER BY M.TME_NAME
LIMIT :offset,:limit
