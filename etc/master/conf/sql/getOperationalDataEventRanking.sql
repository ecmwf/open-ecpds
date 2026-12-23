#menu "ECpdsBase"
#name "getOperationalDataEventRanking"
#group "select"
#timeout "5"
#prompt "since;Start of the window, milliseconds;;"
#prompt "upTo;End of the window, milliseconds;;"
#prompt "by;user, destination, protocol, server or direction;;"
#prompt "metric;files or bytes;;"
#prompt "user;Data user (empty for any);;"
#prompt "destination;Destination (empty for any);;"
#prompt "protocol;Protocol (empty for any);;"
#prompt "upload;1 uploads, 0 downloads, -1 any;;"
#prompt "limit;Maximum rows;;"
#bind "since;LONG"
#bind "upTo;LONG"
#bind "by;STRING"
#bind "metric;STRING"
#bind "user;STRING"
#bind "destination;STRING"
#bind "protocol;STRING"
#bind "upload;INTEGER"
#bind "limit;INTEGER"
SELECT CASE :by WHEN 'user' THEN CONVERT(IFNULL(H.INH_USER_NAME,'') USING utf8mb4)
    WHEN 'destination' THEN CONVERT(H.INH_DESTINATION USING utf8mb4)
    WHEN 'protocol' THEN CONVERT(IFNULL(H.INH_PROTOCOL,'') USING utf8mb4)
    WHEN 'server' THEN CONVERT(IFNULL(H.INH_TRANSFER_SERVER,'') USING utf8mb4)
    ELSE IF(H.INH_UPLOAD<>0,'upload','download') END AS NAME,
  COUNT(*) AS FILES,SUM(IFNULL(H.INH_SENT,0)) AS BYTES,SUM(IFNULL(H.INH_DURATION,0)) AS DURATION,MAX(H.INH_START_TIME) AS LAST_AT
FROM INCOMING_HISTORY H
WHERE H.INH_START_TIME >= :since AND H.INH_START_TIME < :upTo
  AND (:user='' OR H.INH_USER_NAME=:user)
  AND (:destination='' OR H.INH_DESTINATION=:destination)
  AND (:protocol='' OR H.INH_PROTOCOL=:protocol)
  AND (:upload<0 OR H.INH_UPLOAD=:upload)
GROUP BY NAME
ORDER BY IF(:metric='bytes',SUM(IFNULL(H.INH_SENT,0)),COUNT(*)) DESC,NAME
LIMIT :limit
