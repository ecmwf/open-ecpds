#menu "ECpdsBase"
#name "getWeatherUploads"
#group "select"
#timeout "30"

#prompt "since;Start timestamp;%"
#bind "since;LONG"
#prompt "until;End timestamp;%"
#bind "until;LONG"
#prompt "cursorTime;Upload cursor timestamp;%"
#bind "cursorTime;LONG"
#prompt "cursorId;Upload cursor identifier;%"
#bind "cursorId;LONG"

## The deliveries (DONE transfers, with the host that received the file) queued in the window, oldest
## first, 500 at a time. The deleted and the live transfers are read as two ordered index ranges
## (STA_CODE, DAT_DELETED, DAT_QUEUE_TIME) and merged, so no sort of the whole window is needed.
SELECT U.DAT_QUEUE_TIME, U.DAT_ID, H.HOS_HOST, F.DAF_SIZE
FROM (
  (SELECT DAT_QUEUE_TIME, DAT_ID, HOS_NAME, DAF_ID
   FROM DATA_TRANSFER FORCE INDEX (DATA_TRANSFER_DESTINATION_EXT_IDX)
   WHERE STA_CODE = 'DONE' AND DAT_DELETED = 0 AND HOS_NAME IS NOT NULL
     AND DAT_QUEUE_TIME >= :since AND DAT_QUEUE_TIME <= :until
     AND (DAT_QUEUE_TIME > :cursorTime OR (DAT_QUEUE_TIME = :cursorTime AND DAT_ID > :cursorId))
   ORDER BY DAT_QUEUE_TIME, DAT_ID LIMIT 500)
  UNION ALL
  (SELECT DAT_QUEUE_TIME, DAT_ID, HOS_NAME, DAF_ID
   FROM DATA_TRANSFER FORCE INDEX (DATA_TRANSFER_DESTINATION_EXT_IDX)
   WHERE STA_CODE = 'DONE' AND DAT_DELETED = 1 AND HOS_NAME IS NOT NULL
     AND DAT_QUEUE_TIME >= :since AND DAT_QUEUE_TIME <= :until
     AND (DAT_QUEUE_TIME > :cursorTime OR (DAT_QUEUE_TIME = :cursorTime AND DAT_ID > :cursorId))
   ORDER BY DAT_QUEUE_TIME, DAT_ID LIMIT 500)
) U
JOIN HOST H ON H.HOS_NAME = U.HOS_NAME
JOIN DATA_FILE F ON F.DAF_ID = U.DAF_ID
ORDER BY U.DAT_QUEUE_TIME, U.DAT_ID LIMIT 500
