#menu "ECpdsBase"
#name "getOperationalQueueDone"
#group "select"
#timeout "5"
#prompt "destination;Authorized destination;;"
#prompt "since;Earliest scheduled time in milliseconds;;"
#bind "destination;STRING"
#bind "since;LONG"
SELECT COUNT(*) AS N,SUM(COALESCE(T.DAT_SIZE,0)) AS BYTES,MAX(T.DAT_FINISH_TIME) AS LATEST
FROM DATA_TRANSFER T
WHERE T.DES_NAME=:destination AND T.STA_CODE='DONE' AND T.DAT_DELETED=0 AND T.DAT_SCHEDULED_TIME>=:since
