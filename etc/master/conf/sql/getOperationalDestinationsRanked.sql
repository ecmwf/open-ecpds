#menu "ECpdsBase"
#name "getOperationalDestinationsRanked"
#group "select"
#timeout "5"
#prompt "subject;Authenticated local account;;"
#prompt "contains;Case-insensitive part of the destination name (empty for all);;"
#prompt "country;Two-letter country code wanted (empty for any);;"
#prompt "active;Enabled state wanted: 1, 0 or -1 for any;;"
#prompt "status;Scheduler status code wanted (empty for any);;"
#prompt "bad;1 to keep only the destinations having bad transfers;;"
#prompt "minQueued;Minimum number of queued transfers (0 for any);;"
#prompt "stuck;Oldest due queued transfer must be this old in milliseconds (0 for any);;"
#prompt "now;Current time in milliseconds;;"
#prompt "metrics;1 when the per-destination counters are aggregated;;"
#prompt "sort;Order: 1 bad transfers, 2 queued, 3 oldest due transfer, anything else by name;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including continuation sentinel;;"
#bind "subject;STRING"
#bind "contains;STRING"
#bind "country;STRING"
#bind "active;INTEGER"
#bind "status;STRING"
#bind "bad;INTEGER"
#bind "minQueued;INTEGER"
#bind "stuck;LONG"
#bind "now;LONG"
#bind "metrics;INTEGER"
#bind "sort;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
WITH GRANTED AS (
  SELECT DISTINCT C.URL_NAME FROM CAT_URL C
  JOIN CATEGORY K ON K.CAT_ID=C.CAT_ID AND K.CAT_ACTIVE<>0
  JOIN WEU_CAT W ON W.CAT_ID=C.CAT_ID
  JOIN WEB_USER U ON U.WEU_ID=W.WEU_ID AND U.WEU_ACTIVE<>0
  WHERE W.WEU_ID=:subject),
PREFIXES AS (
  SELECT R.URL_NAME,G.URL_NAME IS NOT NULL AS OK FROM URL R
  LEFT JOIN GRANTED G ON G.URL_NAME=R.URL_NAME
  WHERE RIGHT(R.URL_NAME,1)='/' AND EXISTS (SELECT 1 FROM CAT_URL C2 WHERE C2.URL_NAME=R.URL_NAME)),
PS AS (
  SELECT DES_NAME,OK FROM (
    SELECT D.DES_NAME,P.OK,
           ROW_NUMBER() OVER (PARTITION BY D.DES_NAME ORDER BY CHAR_LENGTH(P.URL_NAME) DESC) AS RN
    FROM DESTINATION D JOIN PREFIXES P
      ON LEFT(CONCAT('/do/transfer/destination/',D.DES_NAME),CHAR_LENGTH(P.URL_NAME))=P.URL_NAME
    WHERE LOCATE(LOWER(:contains),LOWER(D.DES_NAME))>0) X
  WHERE RN=1
  LIMIT 18446744073709551615),
PF AS (
  SELECT DES_NAME,OK FROM (
    SELECT D.DES_NAME,P.OK,
           ROW_NUMBER() OVER (PARTITION BY D.DES_NAME ORDER BY CHAR_LENGTH(P.URL_NAME) DESC) AS RN
    FROM DESTINATION D JOIN PREFIXES P
      ON LEFT(CONCAT('/do/monitoring/unsuccessful/',D.DES_NAME),CHAR_LENGTH(P.URL_NAME))=P.URL_NAME
    WHERE LOCATE(LOWER(:contains),LOWER(D.DES_NAME))>0) X
  WHERE RN=1
  LIMIT 18446744073709551615),
M AS (
  SELECT T.DES_NAME,SUM(T.STA_CODE='WAIT') AS QN,SUM(T.STA_CODE='EXEC') AS XN,
         MIN(IF(T.STA_CODE='WAIT' AND T.DAT_SCHEDULED_TIME<=:now,T.DAT_SCHEDULED_TIME,NULL)) AS OLD
  FROM DATA_TRANSFER T WHERE :metrics=1 AND T.DAT_DELETED=0 AND T.STA_CODE IN ('WAIT','EXEC')
  GROUP BY T.DES_NAME
  LIMIT 18446744073709551615),
B AS (
  SELECT T.DES_NAME,COUNT(*) AS BN FROM DATA_TRANSFER T
  WHERE :metrics=1 AND T.DAT_DELETED=0 AND (
    (T.STA_CODE='WAIT' AND T.DAT_START_COUNT>0)
    OR (T.STA_CODE='RETR' AND T.DAT_USER_STATUS IS NULL AND (T.DAT_COMMENT LIKE 'Requeued by scheduler%' OR T.DAT_COMMENT LIKE 'Maximum retry limit reached%'))
    OR (T.STA_CODE='STOP' AND T.DAT_USER_STATUS IS NULL)
    OR T.STA_CODE='FAIL')
  GROUP BY T.DES_NAME
  LIMIT 18446744073709551615)
SELECT D.DES_NAME,D.DES_ACTIVE,D.STA_CODE,D.DES_USER_STATUS,D.COU_ISO,
  COALESCE(IF(XF.URL_NAME IS NULL,NULL,GF.URL_NAME IS NOT NULL),PF.OK,0) AS FAILURES_PERMITTED,
  IF(COALESCE(IF(XF.URL_NAME IS NULL,NULL,GF.URL_NAME IS NOT NULL),PF.OK,0)=1,COALESCE(B.BN,0),0) AS BAD_COUNT,
  COALESCE(M.QN,0) AS QUEUED,COALESCE(M.XN,0) AS TRANSFERRING,M.OLD AS OLDEST_DUE
FROM DESTINATION D
LEFT JOIN URL XS ON XS.URL_NAME=CONCAT('/do/transfer/destination/',D.DES_NAME)
LEFT JOIN GRANTED GS ON GS.URL_NAME=XS.URL_NAME
LEFT JOIN PS ON PS.DES_NAME=D.DES_NAME
LEFT JOIN URL XF ON XF.URL_NAME=CONCAT('/do/monitoring/unsuccessful/',D.DES_NAME)
LEFT JOIN GRANTED GF ON GF.URL_NAME=XF.URL_NAME
LEFT JOIN PF ON PF.DES_NAME=D.DES_NAME
LEFT JOIN M ON M.DES_NAME=D.DES_NAME
LEFT JOIN B ON B.DES_NAME=D.DES_NAME
WHERE LOCATE(LOWER(:contains),LOWER(D.DES_NAME))>0
  AND COALESCE(IF(XS.URL_NAME IS NULL,NULL,GS.URL_NAME IS NOT NULL),PS.OK,0)=1
  AND (:country='' OR D.COU_ISO=:country)
  AND (:active<0 OR D.DES_ACTIVE=:active) AND (:status='' OR D.STA_CODE=:status)
  AND (:bad=0 OR (COALESCE(IF(XF.URL_NAME IS NULL,NULL,GF.URL_NAME IS NOT NULL),PF.OK,0)=1 AND COALESCE(B.BN,0)>0))
  AND (:minQueued=0 OR COALESCE(M.QN,0)>=:minQueued)
  AND (:stuck=0 OR (M.OLD IS NOT NULL AND :now-M.OLD>=:stuck))
ORDER BY CASE :sort
  WHEN 1 THEN -IF(COALESCE(IF(XF.URL_NAME IS NULL,NULL,GF.URL_NAME IS NOT NULL),PF.OK,0)=1,COALESCE(B.BN,0),0)
  WHEN 2 THEN -COALESCE(M.QN,0)
  WHEN 3 THEN -COALESCE(:now-M.OLD,0)
  ELSE 0 END,D.DES_NAME
LIMIT :limit OFFSET :offset
