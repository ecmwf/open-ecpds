##
## References
##
#menu "ECpdsBase"
#name "searchDataTransfersByMetadata"
#group "select"

##
## Variable(s)
##
#prompt "destination;Destination name;%"
#bind "destination;STRING"
#prompt "metadata;Rules on the metadata of the data files;%"
#bind "metadata;FRAGMENT"
#prompt "from;From which date;%;java.sql.Timestamp"
#bind "from;LONG"
#prompt "to;To what date;%;java.sql.Timestamp"
#bind "to;LONG"
#prompt "currentTimeMillis;Current Time in Milliseconds;;long"
#bind "currentTimeMillis;LONG"
#prompt "limit;Maximum number of rows;%"
#bind "limit;INTEGER"

##
## Request(s)
##
SELECT DAT_ID, DAT_SIZE, DAT_TARGET, DAT_SCHEDULED_TIME, DAT_TIME_BASE,
  DF.DAF_ID AS FILE_VERSION_ID, DF.DAF_FILE_INSTANCE
FROM
  DATA_TRANSFER DT USE INDEX(destinationFilters), DATA_FILE DF
WHERE
  DT.DES_NAME = :destination
  AND DT.DAF_ID = DF.DAF_ID
  AND DT.DAT_TIME_BASE >= :from
  AND DT.DAT_TIME_BASE < :to
  AND DT.STA_CODE NOT IN ('INIT', 'SCHE', 'FETC')
  AND DT.DAT_QUEUE_TIME < :currentTimeMillis
  AND DT.DAT_DELETED = 0
  :metadata
ORDER BY DT.DAT_TIME_BASE DESC, DT.DAT_ID DESC
LIMIT :limit
