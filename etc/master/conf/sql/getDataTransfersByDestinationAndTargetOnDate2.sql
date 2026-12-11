##
## References
##
#menu "ECpdsBase"
#name "getDataTransfersByDestinationAndTargetOnDate2"
#group "select"

##
## Variable(s)
##
#prompt "destination;Destination name;%"
#bind "destination;STRING"
#prompt "fromDate;From date;%;java.sql.Timestamp"
#bind "fromDate;LONG"
#prompt "toDate;To date;%;java.sql.Timestamp"
#bind "toDate;LONG"
#prompt "target;Target name;%"
#bind "target;STRING"
#prompt "currentTimeMillis;Current Time in Milliseconds;;long"
#bind "currentTimeMillis;LONG"
#prompt "sort; Column (1=DAT_SIZE,2=DAT_TARGET,3=DAT_SCHEDULED_TIME);%;%|-1|1|2|3"
#prompt "order; Ordering (Descending=2,Ascending=1);%;%|-1|1|2"

##
## Request(s)
##
SELECT DAT_ID, DAT_SIZE, DAT_TARGET, DAT_SCHEDULED_TIME, DAT_QUEUE_TIME, DAT_TIME_BASE,
  DAF.DAF_ID AS FILE_VERSION_ID, DAF.DAF_FILE_INSTANCE
FROM
  DATA_TRANSFER DAT
  LEFT JOIN DATA_FILE DAF ON DAF.DAF_ID = DAT.DAF_ID
WHERE
  DAT.DES_NAME = :destination
#if ('$target' != '')
  AND DAT.DAT_TARGET LIKE :target
#fi
  AND DAT.STA_CODE NOT IN ('INIT', 'SCHE', 'FETC')
  AND DAT.DAT_QUEUE_TIME < :currentTimeMillis
  AND DAT.DAT_DELETED = 0
  AND DAT.DAT_TIME_BASE >= :fromDate
  AND DAT.DAT_TIME_BASE < :toDate
ORDER BY
#if ('$sort' == '1')
  (DAT_SIZE IS NULL), DAT_SIZE
#fi
#if ('$sort' == '2')
  (DAT_TARGET IS NULL), DAT_TARGET
#fi
#if ('$sort' == '3')
  DAT_SCHEDULED_TIME
#fi
#if ('$order' == '1')
  ASC,
#fi
#if ('$order' == '2')
  DESC,
#fi
DAT_ID DESC
