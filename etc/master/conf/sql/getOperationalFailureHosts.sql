#menu "ECpdsBase"
#name "getOperationalFailureHosts"
#group "select"
#timeout "10"
#prompt "destination;Authorized destination;;"
#prompt "from;Inclusive start of the window in milliseconds;;"
#prompt "until;Exclusive end of the window in milliseconds;;"
#bind "destination;STRING"
#bind "from;LONG"
#bind "until;LONG"
## One row per host and hour of the window: the history entries, the ones flagged as errors, the deliveries
## (status DONE) and the first and last error and delivery.
SELECT R.HOS_NAME AS HOST_ID,H.HOS_NICKNAME,FLOOR(R.TRH_TIME/3600000) AS HOUR_BUCKET,
  COUNT(*) AS ENTRIES,SUM(R.TRH_ERROR<>0) AS ERRORS,SUM(R.STA_CODE='DONE') AS DONE_ENTRIES,
  MIN(IF(R.TRH_ERROR<>0,R.TRH_TIME,NULL)) AS FIRST_ERROR,MAX(IF(R.TRH_ERROR<>0,R.TRH_TIME,NULL)) AS LAST_ERROR,
  MAX(IF(R.STA_CODE='DONE',R.TRH_TIME,NULL)) AS LAST_DONE
FROM TRANSFER_HISTORY R LEFT JOIN HOST H ON H.HOS_NAME=R.HOS_NAME
WHERE R.DES_NAME=:destination AND R.TRH_TIME>=:from AND R.TRH_TIME<:until
GROUP BY R.HOS_NAME,HOUR_BUCKET
LIMIT 5000
