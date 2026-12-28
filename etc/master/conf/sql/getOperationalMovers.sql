#menu "ECpdsBase"
#name "getOperationalMovers"
#group "select"
#timeout "5"
#prompt "search;Part of the name or host (empty for any);;"
#prompt "group;Transfer group (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "group;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT S.TRS_NAME,S.TRG_NAME,S.TRS_HOST,S.TRS_PORT,S.TRS_ACTIVE,S.TRS_REPLICATE,S.TRS_CHECK,S.TRS_MAX_TRANSFERS,
  S.TRS_LAST_UPDATE,
  (SELECT A.MAS_AVAILABLE FROM MOVER_AVAILABILITY_SNAPSHOT A WHERE A.MAS_MOVER=S.TRS_NAME ORDER BY A.MAS_MINUTE DESC LIMIT 1) AS AVAILABLE,
  (SELECT UNIX_TIMESTAMP(MAX(A.MAS_MINUTE))*1000 FROM MOVER_AVAILABILITY_SNAPSHOT A WHERE A.MAS_MOVER=S.TRS_NAME) AS AVAILABLE_AT,
  (SELECT ROUND(100*AVG(A.MAS_AVAILABLE),1) FROM MOVER_AVAILABILITY_SNAPSHOT A WHERE A.MAS_MOVER=S.TRS_NAME AND A.MAS_MINUTE>=NOW()-INTERVAL 24 HOUR) AS UPTIME_24H
FROM TRANSFER_SERVER S
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(S.TRS_NAME))>0 OR LOCATE(LOWER(:search),LOWER(S.TRS_HOST))>0)
  AND (:group='' OR S.TRG_NAME=:group)
  AND (:enabled<0 OR S.TRS_ACTIVE=:enabled)
ORDER BY S.TRG_NAME,S.TRS_NAME
LIMIT :offset,:limit
