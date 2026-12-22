##
## References
##
#menu "ECpdsBase"
#name "getDirectoriesByDestinationAndTarget"
#group "select"

##
## Variable(s)
##
#prompt "destination;Destination name;%"
#bind "destination;STRING"
#prompt "target;Prefix of the targets (LIKE pattern);%"
#bind "target;STRING"
#prompt "deep;Pattern of the targets below a sub-directory;%"
#bind "deep;STRING"
#prompt "irregular;Pattern of the targets that are not aggregated;%"
#bind "irregular;STRING"
#prompt "skip;Position of the sub-directory name in the target;%"
#bind "skip;INTEGER"
#prompt "currentTimeMillis;Current Time in Milliseconds;;long"
#bind "currentTimeMillis;LONG"

##
## Request(s)
##
SELECT SUBSTRING_INDEX(SUBSTRING(TRIM(LEADING '/' FROM DAT.DAT_TARGET), :skip), '/', 1) AS DIR_NAME,
  MAX(DAT.DAT_SCHEDULED_TIME) AS DIR_TIME, MAX(DAT.DAT_ID) AS DIR_ID
FROM
  DATA_TRANSFER DAT
WHERE
  DAT.DES_NAME = :destination
  AND (DAT.DAT_TARGET LIKE :target OR DAT.DAT_TARGET LIKE CONCAT('/', :target))
  AND TRIM(LEADING '/' FROM DAT.DAT_TARGET) LIKE :deep
  AND DAT.DAT_TARGET NOT REGEXP :irregular
  AND DAT.STA_CODE NOT IN ('INIT', 'SCHE', 'FETC')
  AND DAT.DAT_QUEUE_TIME < :currentTimeMillis
  AND DAT.DAT_DELETED = 0
GROUP BY BINARY DIR_NAME
