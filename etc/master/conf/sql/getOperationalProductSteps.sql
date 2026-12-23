#menu "ECpdsBase"
#name "getOperationalProductSteps"
#group "select"
#timeout "5"
#prompt "since;Start of the window (scheduled time), milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "now;Current time, milliseconds;;"
#prompt "product;Product (stream), empty for any;;"
#prompt "time;Cycle time, empty for any;;"
#prompt "type;Product type, empty for any;;"
#prompt "step;Step, -1 for any;;"
#prompt "status;INIT, EXEC or DONE, empty for any;;"
#prompt "late;1 late only, 0 not late only, -1 any;;"
#prompt "beforeTime;Keyset: scheduled time of the last row of the previous page;;"
#prompt "beforeId;Keyset: identifier of that row;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "now;LONG"
#bind "product;STRING"
#bind "time;STRING"
#bind "type;STRING"
#bind "step;LONG"
#bind "status;STRING"
#bind "late;INTEGER"
#bind "beforeTime;LONG"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT P.PRS_ID,P.PRS_STREAM,P.PRS_TIME,P.PRS_STEP,P.PRS_TYPE,P.STA_CODE,P.PRS_SCHEDULE_TIME,P.PRS_LAST_UPDATE,P.PRS_TIME_BASE,
  P.PRS_BUFFER,P.PRS_COMMENT,P.PRS_USER_STATUS,((P.PRS_SCHEDULE_TIME - IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,:now)) DIV 60000 + IFNULL(P.PRS_BUFFER,0) DIV 60000) AS MINUTES_AHEAD
FROM PRODUCT_STATUS P
WHERE P.PRS_SCHEDULE_TIME >= :since AND P.PRS_SCHEDULE_TIME < :upTo
  AND (P.PRS_SCHEDULE_TIME < :beforeTime OR (P.PRS_SCHEDULE_TIME = :beforeTime AND P.PRS_ID < :beforeId))
  AND (:product='' OR P.PRS_STREAM=:product)
  AND (:time='' OR P.PRS_TIME=:time)
  AND (:type='' OR P.PRS_TYPE=:type)
  AND (:step<0 OR P.PRS_STEP=:step)
  AND (:status='' OR P.STA_CODE=:status)
  AND (:late<0 OR (((P.PRS_SCHEDULE_TIME - IF(P.STA_CODE='DONE',P.PRS_LAST_UPDATE,:now)) DIV 60000 + IFNULL(P.PRS_BUFFER,0) DIV 60000) < 0) = (:late=1))
ORDER BY P.PRS_SCHEDULE_TIME DESC,P.PRS_ID DESC
LIMIT :limit
