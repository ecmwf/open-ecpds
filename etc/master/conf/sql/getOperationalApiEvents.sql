#menu "ECpdsBase"
#name "getOperationalApiEvents"
#group "select"
#timeout "5"
#prompt "since;Start of the window, milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "client;API client (empty for any);;"
#prompt "success;1 successful only, 0 refused only, -1 any;;"
#prompt "service;Part of the service name (empty for any);;"
#prompt "search;Part of the message (empty for any);;"
#prompt "beforeTime;Keyset: time of the last row of the previous page;;"
#prompt "beforeId;Keyset: identifier of that row;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "client;STRING"
#bind "success;INTEGER"
#bind "service;STRING"
#bind "search;STRING"
#bind "beforeTime;LONG"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT A.APE_ID,A.APU_ID,A.APE_SERVICE,A.APE_HOST,A.APE_DATE,A.APE_SUCCESS,A.APE_MESSAGE
FROM API_EVENT A
WHERE A.APE_DATE >= :since AND A.APE_DATE < :upTo
  AND (A.APE_DATE < :beforeTime OR (A.APE_DATE = :beforeTime AND A.APE_ID < :beforeId))
  AND (:client='' OR A.APU_ID=:client)
  AND (:success<0 OR A.APE_SUCCESS=:success)
  AND (:service='' OR LOCATE(LOWER(:service),LOWER(A.APE_SERVICE))>0)
  AND (:search='' OR LOCATE(LOWER(:search),LOWER(IFNULL(A.APE_MESSAGE,'')))>0)
ORDER BY A.APE_DATE DESC,A.APE_ID DESC
LIMIT :limit
