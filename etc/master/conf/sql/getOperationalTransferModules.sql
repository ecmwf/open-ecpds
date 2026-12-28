#menu "ECpdsBase"
#name "getOperationalTransferModules"
#group "select"
#timeout "5"
#prompt "search;Part of the name or class (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT E.ECM_NAME,E.ECM_CLASSE,E.ECM_ACTIVE,
  (SELECT COUNT(*) FROM TRANSFER_METHOD M WHERE M.ECM_NAME=E.ECM_NAME) AS METHODS
FROM ECTRANS_MODULE E
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(E.ECM_NAME))>0 OR LOCATE(LOWER(:search),LOWER(E.ECM_CLASSE))>0)
  AND (:enabled<0 OR E.ECM_ACTIVE=:enabled)
ORDER BY E.ECM_NAME
LIMIT :offset,:limit
