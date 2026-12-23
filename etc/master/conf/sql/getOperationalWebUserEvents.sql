#menu "ECpdsBase"
#name "getOperationalWebUserEvents"
#group "select"
#timeout "5"
#prompt "since;Start of the window, local date and time;;"
#prompt "upTo;End of the window, local date and time;;"
#prompt "user;Web user (empty for any);;"
#prompt "search;Part of the action or comment (empty for any);;"
#prompt "failed;1 failed actions only, 0 successful only, -1 any;;"
#prompt "beforeTime;Keyset: local time of the last row of the previous page;;"
#prompt "beforeId;Keyset: identifier of that row;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "since;STRING"
#bind "upTo;STRING"
#bind "user;STRING"
#bind "search;STRING"
#bind "failed;INTEGER"
#bind "beforeTime;STRING"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT E.EVE_ID,E.EVE_DATE,E.EVE_TIME,A.ECU_NAME,A.ACT_PLUGIN,A.ACT_HOST,E.EVE_ACTION,E.EVE_COMMENT,E.EVE_ERROR
FROM EVENT E FORCE INDEX (EVE_DATE_ACT_ID) STRAIGHT_JOIN ACTIVITY A ON A.ACT_ID=E.ACT_ID
WHERE E.EVE_DATE BETWEEN DATE(:since) AND DATE(:upTo)
  AND TIMESTAMP(E.EVE_DATE,E.EVE_TIME) >= :since AND TIMESTAMP(E.EVE_DATE,E.EVE_TIME) < :upTo
  AND E.EVE_ACTION NOT IN ('login','logout')
  AND (TIMESTAMP(E.EVE_DATE,E.EVE_TIME) < :beforeTime OR (TIMESTAMP(E.EVE_DATE,E.EVE_TIME) = :beforeTime AND E.EVE_ID < :beforeId))
  AND (:user='' OR A.ECU_NAME=:user)
  AND (:failed<0 OR E.EVE_ERROR=:failed)
  AND (:search='' OR LOCATE(LOWER(:search),LOWER(E.EVE_ACTION))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(E.EVE_COMMENT,'')))>0)
ORDER BY TIMESTAMP(E.EVE_DATE,E.EVE_TIME) DESC,E.EVE_ID DESC
LIMIT :limit
