#menu "ECpdsBase"
#name "getOperationalProductSummary"
#group "select"
#timeout "5"
#prompt "since;Start of the window (scheduled time), milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "now;Current time, milliseconds;;"
#prompt "product;Product (stream), empty for any;;"
#prompt "time;Cycle time, empty for any;;"
#prompt "type;Product type, empty for any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "now;LONG"
#bind "product;STRING"
#bind "time;STRING"
#bind "type;STRING"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT P.PRS_STREAM,P.PRS_TIME,IFNULL(P.PRS_TIME_BASE,0) AS TIME_BASE,
  COUNT(*) AS STEPS,SUM(P.STA_CODE='DONE') AS COMPLETED,SUM(P.STA_CODE='EXEC') AS STARTED,SUM(P.STA_CODE='INIT') AS EXPECTED,
  SUM(((P.PRS_SCHEDULE_TIME - IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,:now)) DIV 60000 + IFNULL(P.PRS_BUFFER,0) DIV 60000) < 0) AS LATE,SUM(P.STA_CODE='INIT' AND ((P.PRS_SCHEDULE_TIME - IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,:now)) DIV 60000 + IFNULL(P.PRS_BUFFER,0) DIV 60000) < -15) AS NOT_RECEIVED,MIN(((P.PRS_SCHEDULE_TIME - IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,:now)) DIV 60000 + IFNULL(P.PRS_BUFFER,0) DIV 60000)) AS WORST_MINUTES_AHEAD,
  MIN(P.PRS_SCHEDULE_TIME) AS FIRST_SCHEDULED,MAX(P.PRS_SCHEDULE_TIME) AS LAST_SCHEDULED,
  MIN(IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,NULL)) AS FIRST_ARRIVAL,MAX(IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,NULL)) AS LAST_ARRIVAL
FROM PRODUCT_STATUS P
WHERE P.PRS_SCHEDULE_TIME >= :since AND P.PRS_SCHEDULE_TIME < :upTo
  AND (:product='' OR P.PRS_STREAM=:product)
  AND (:time='' OR P.PRS_TIME=:time)
  AND (:type='' OR P.PRS_TYPE=:type)
GROUP BY P.PRS_STREAM,P.PRS_TIME,IFNULL(P.PRS_TIME_BASE,0)
ORDER BY TIME_BASE DESC,P.PRS_STREAM,P.PRS_TIME
LIMIT :offset,:limit
