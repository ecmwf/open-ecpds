#menu "ECpdsBase"
#name "getOperationalQueue"
#group "select"
#timeout "5"
#prompt "destination;Authorized destination;;"
#bind "destination;STRING"
SELECT T.STA_CODE,COUNT(*) AS N,MIN(T.DAT_SCHEDULED_TIME) AS OLDEST,SUM(COALESCE(T.DAT_SIZE,0)) AS BYTES
FROM DATA_TRANSFER T
WHERE T.DES_NAME=:destination AND T.DAT_DELETED=0
  AND T.STA_CODE IN ('INIT','SCHE','FETC','HOLD','WAIT','EXEC','RETR','STOP','FAIL','INTR')
GROUP BY T.STA_CODE
ORDER BY T.STA_CODE
