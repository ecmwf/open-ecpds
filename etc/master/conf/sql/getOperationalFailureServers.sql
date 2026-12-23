#menu "ECpdsBase"
#name "getOperationalFailureServers"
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
## The history entries and errors per transfer server: the one recorded on the entry (RECORDED counts those) and, for
## the entries recorded before that, the one the transfer was last given to.
SELECT COALESCE(R.TRS_NAME,D.TRS_NAME) AS SERVER,COUNT(*) AS ENTRIES,SUM(R.TRH_ERROR<>0) AS ERRORS,
  SUM(R.STA_CODE='DONE') AS DONE_ENTRIES,SUM(R.TRS_NAME IS NOT NULL) AS RECORDED
FROM TRANSFER_HISTORY R LEFT JOIN DATA_TRANSFER D ON D.DAT_ID=R.DAT_ID
WHERE R.DES_NAME=:destination AND R.TRH_TIME>=:from AND R.TRH_TIME<:until AND (:hostId=0 OR R.HOS_NAME=:hostId)
GROUP BY COALESCE(R.TRS_NAME,D.TRS_NAME)
LIMIT 50
