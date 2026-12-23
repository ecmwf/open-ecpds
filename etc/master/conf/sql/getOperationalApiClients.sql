#menu "ECpdsBase"
#name "getOperationalApiClients"
#group "select"
#timeout "5"
#prompt "search;Part of the identifier or comment (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT A.APU_ID,A.APU_COMMENT,A.APU_ACTIVE,A.APU_CREATED,A.APU_LAST_USED,A.COU_ISO,
  (SELECT COUNT(*) FROM API_PERMISSION P WHERE P.APU_ID=A.APU_ID) AS PERMISSIONS
FROM API_CLIENT A
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(A.APU_ID))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(A.APU_COMMENT,'')))>0)
  AND (:enabled<0 OR A.APU_ACTIVE=:enabled)
ORDER BY A.APU_ID
LIMIT :offset,:limit
