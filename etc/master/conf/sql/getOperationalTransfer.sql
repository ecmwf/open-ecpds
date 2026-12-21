#menu "ECpdsBase"
#name "getOperationalTransfer"
#group "select"
#timeout "3"
#prompt "destination;Authorized destination;;"
#prompt "transfer;Transfer identifier;;"
#bind "destination;STRING"
#bind "transfer;LONG"
SELECT T.DAT_ID,T.DAT_TARGET,T.STA_CODE,T.DAT_SIZE,T.DAT_SENT,T.DAT_TIME_BASE,T.DAT_SCHEDULED_TIME,T.DAT_QUEUE_TIME,
  T.DAT_START_TIME,T.DAT_FINISH_TIME,T.DAT_FAILED_TIME,T.DAT_START_COUNT,T.DAT_REQUEUE_COUNT,T.DAT_COMMENT,T.DAT_USER_STATUS,
  H.HOS_NICKNAME
FROM DATA_TRANSFER T LEFT JOIN HOST H ON H.HOS_NAME=T.HOS_NAME
WHERE T.DAT_ID=:transfer AND T.DES_NAME=:destination AND T.DAT_DELETED=0
