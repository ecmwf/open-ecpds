#menu "ECpdsBase"
#name "getOperationalFailurePatterns"
#group "select"
#timeout "10"
#prompt "destination;Authorized destination;;"
#prompt "from;Inclusive start of the window in milliseconds;;"
#prompt "until;Exclusive end of the window in milliseconds;;"
#prompt "hostId;Host identifier, 0 for every host;;"
#bind "destination;STRING"
#bind "from;LONG"
#bind "until;LONG"
#bind "hostId;LONG"
## The error texts of the window, the most frequent first. The parts that change from one error to the next
## (addresses, paths, numbers) are replaced BEFORE the grouping, so that the same error for another file or port
## is counted once; EXAMPLE is one of the original texts.
SELECT R.HOS_NAME AS HOST_ID,
  REGEXP_REPLACE(REGEXP_REPLACE(REGEXP_REPLACE(IFNULL(R.TRH_COMMENT,''),'[0-9]+[.][0-9]+[.][0-9]+[.][0-9]+','<ip>'),
    '(?<![A-Za-z0-9_])/[A-Za-z0-9_./@+=~,-]+','<path>'),'[0-9]+','#') AS COMMENT,
  COUNT(*) AS ERRORS,MIN(R.TRH_TIME) AS FIRST_AT,MAX(R.TRH_TIME) AS LAST_AT,MAX(R.TRH_COMMENT) AS EXAMPLE
FROM TRANSFER_HISTORY R
WHERE R.DES_NAME=:destination AND R.TRH_TIME>=:from AND R.TRH_TIME<:until AND R.TRH_ERROR<>0
  AND (:hostId=0 OR R.HOS_NAME=:hostId)
GROUP BY R.HOS_NAME,COMMENT
ORDER BY ERRORS DESC
LIMIT 400
