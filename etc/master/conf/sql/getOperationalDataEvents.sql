#menu "ECpdsBase"
#name "getOperationalDataEvents"
#group "select"
#timeout "5"
#prompt "since;Start of the window, milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "user;Data user (empty for any);;"
#prompt "destination;Destination (empty for any);;"
#prompt "protocol;Protocol (empty for any);;"
#prompt "upload;1 uploads, 0 downloads, -1 any;;"
#prompt "search;Part of the file name (empty for any);;"
#prompt "beforeTime;Keyset: start time of the last row of the previous page;;"
#prompt "beforeId;Keyset: identifier of that row;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "user;STRING"
#bind "destination;STRING"
#bind "protocol;STRING"
#bind "upload;INTEGER"
#bind "search;STRING"
#bind "beforeTime;LONG"
#bind "beforeId;LONG"
#bind "limit;INTEGER"
SELECT H.INH_ID,H.INH_USER_NAME,H.INH_DESTINATION,H.INH_FILE_NAME,H.INH_FILE_SIZE,H.INH_START_TIME,H.INH_DURATION,H.INH_SENT,
  H.INH_PROTOCOL,H.INH_TRANSFER_SERVER,H.INH_HOST_ADDRESS,H.INH_UPLOAD,H.DAT_ID
FROM INCOMING_HISTORY H
WHERE H.INH_START_TIME >= :since AND H.INH_START_TIME < :upTo
  AND (H.INH_START_TIME < :beforeTime OR (H.INH_START_TIME = :beforeTime AND H.INH_ID < :beforeId))
  AND (:user='' OR H.INH_USER_NAME=:user)
  AND (:destination='' OR H.INH_DESTINATION=:destination)
  AND (:protocol='' OR H.INH_PROTOCOL=:protocol)
  AND (:upload<0 OR H.INH_UPLOAD=:upload)
  AND (:search='' OR LOCATE(LOWER(:search),LOWER(IFNULL(H.INH_FILE_NAME,'')))>0)
ORDER BY H.INH_START_TIME DESC,H.INH_ID DESC
LIMIT :limit
