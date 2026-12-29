#menu "ECpdsBase"
#name "getOperationalHostErrors"
#group "select"
#timeout "5"
#prompt "since;Start of the recent period in milliseconds;;"
#bind "since;LONG"
SELECT HOS_NAME AS HOST_ID,COUNT(*) AS ENTRIES,SUM(TRH_ERROR<>0) AS ERRORS,
  MAX(IF(TRH_ERROR<>0,TRH_TIME,NULL)) AS LAST_ERROR_TIME
FROM TRANSFER_HISTORY WHERE TRH_TIME>=:since GROUP BY HOS_NAME
