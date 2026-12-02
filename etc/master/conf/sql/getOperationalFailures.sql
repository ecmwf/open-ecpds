#menu "ECpdsBase"
#name "getOperationalFailures"
#group "select"
#timeout "3"
#prompt "destination;Authorized destination;;"
#prompt "from;Inclusive problem time in milliseconds;;"
#prompt "until;Exclusive problem time in milliseconds;;"
#prompt "beforeTime;Exclusive cursor time in milliseconds;;"
#prompt "beforeId;Exclusive cursor transfer identifier;;"
#prompt "limit;Maximum rows including continuation sentinel;;"
#bind "destination;STRING"
#bind "from;LONG"
#bind "until;LONG"
#bind "beforeTime;LONG"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT DAT_ID,DAT_FAILED_TIME,STA_CODE FROM DATA_TRANSFER
WHERE DES_NAME=:destination AND DAT_DELETED=0
  AND DAT_FAILED_TIME>=:from AND DAT_FAILED_TIME<:until
  AND (DAT_FAILED_TIME<:beforeTime OR (DAT_FAILED_TIME=:beforeTime AND DAT_ID<:beforeId))
ORDER BY DAT_FAILED_TIME DESC,DAT_ID DESC
LIMIT :limit
