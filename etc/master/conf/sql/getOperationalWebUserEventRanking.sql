#menu "ECpdsBase"
#name "getOperationalWebUserEventRanking"
#group "select"
#timeout "5"
#prompt "since;Start of the window, local date and time;;"
#prompt "upTo;End of the window, local date and time;;"
#prompt "by;user or action;;"
#prompt "user;Web user (empty for any);;"
#prompt "limit;Maximum rows;;"
#bind "since;STRING"
#bind "upTo;STRING"
#bind "by;STRING"
#bind "user;STRING"
#bind "limit;INTEGER"
SELECT CASE :by WHEN 'user' THEN CONVERT(A.ECU_NAME USING utf8mb4) ELSE CONVERT(LEFT(E.EVE_ACTION,100) USING utf8mb4) END AS NAME,
  COUNT(*) AS EVENTS,SUM(E.EVE_ERROR<>0) AS FAILED,MAX(TIMESTAMP(E.EVE_DATE,E.EVE_TIME)) AS LAST_AT
FROM EVENT E FORCE INDEX (EVE_DATE_ACT_ID) STRAIGHT_JOIN ACTIVITY A ON A.ACT_ID=E.ACT_ID
WHERE E.EVE_DATE BETWEEN DATE(:since) AND DATE(:upTo)
  AND TIMESTAMP(E.EVE_DATE,E.EVE_TIME) >= :since AND TIMESTAMP(E.EVE_DATE,E.EVE_TIME) < :upTo
  AND E.EVE_ACTION NOT IN ('login','logout')
  AND (:user='' OR A.ECU_NAME=:user)
GROUP BY NAME
ORDER BY EVENTS DESC,NAME
LIMIT :limit
