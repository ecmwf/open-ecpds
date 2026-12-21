#menu "ECpdsBase"
#name "getOperationalTransfers"
#group "select"
#timeout "5"
#prompt "destination;Authorized destination;;"
#prompt "from;Inclusive product time in milliseconds;;"
#prompt "until;Exclusive product time in milliseconds;;"
#prompt "target;Part of the target name (empty for any);;"
#prompt "status;Transfer status code (empty for any);;"
#prompt "beforeTime;Exclusive cursor product time in milliseconds;;"
#prompt "beforeId;Exclusive cursor transfer identifier;;"
#prompt "limit;Maximum rows including continuation sentinel;;"
#bind "destination;STRING"
#bind "from;LONG"
#bind "until;LONG"
#bind "target;STRING"
#bind "status;STRING"
#bind "beforeTime;LONG"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT T.DAT_ID,T.DAT_TARGET,T.STA_CODE,T.DAT_SIZE,T.DAT_SENT,T.DAT_TIME_BASE,T.DAT_SCHEDULED_TIME,T.DAT_START_TIME,
  T.DAT_FINISH_TIME,T.DAT_START_COUNT,T.DAT_REQUEUE_COUNT,T.DAT_COMMENT,T.DAT_USER_STATUS
FROM DATA_TRANSFER T
WHERE T.DES_NAME=:destination AND T.DAT_DELETED=0
  AND T.DAT_TIME_BASE>=:from AND T.DAT_TIME_BASE<:until
  AND (:status='' OR T.STA_CODE=:status)
  AND (:target='' OR LOCATE(LOWER(:target),LOWER(T.DAT_TARGET))>0)
  AND (T.DAT_TIME_BASE<:beforeTime OR (T.DAT_TIME_BASE=:beforeTime AND T.DAT_ID<:beforeId))
ORDER BY T.DAT_TIME_BASE DESC,T.DAT_ID DESC
LIMIT :limit
