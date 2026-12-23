#menu "ECpdsBase"
#name "getOperationalApiEventRanking"
#group "select"
#timeout "5"
#prompt "since;Start of the window, milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "by;client, service or outcome;;"
#prompt "client;API client (empty for any);;"
#prompt "success;1 successful only, 0 refused only, -1 any;;"
#prompt "service;Part of the service name (empty for any);;"
#prompt "limit;Maximum rows;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "by;STRING"
#bind "client;STRING"
#bind "success;INTEGER"
#bind "service;STRING"
#bind "limit;INTEGER"
SELECT CASE :by WHEN 'client' THEN CONVERT(A.APU_ID USING utf8mb4)
    WHEN 'service' THEN CONVERT(LEFT(A.APE_SERVICE,100) USING utf8mb4)
    ELSE IF(A.APE_SUCCESS<>0,'success','refused') END AS NAME,
  COUNT(*) AS EVENTS,SUM(A.APE_SUCCESS=0) AS REFUSED,MAX(A.APE_DATE) AS LAST_AT
FROM API_EVENT A
WHERE A.APE_DATE >= :since AND A.APE_DATE < :upTo
  AND (:client='' OR A.APU_ID=:client)
  AND (:success<0 OR A.APE_SUCCESS=:success)
  AND (:service='' OR LOCATE(LOWER(:service),LOWER(A.APE_SERVICE))>0)
GROUP BY NAME
ORDER BY EVENTS DESC,NAME
LIMIT :limit
