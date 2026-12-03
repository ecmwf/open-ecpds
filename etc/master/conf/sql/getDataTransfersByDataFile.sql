##
## References
##
#menu "ECpdsBase"
#name "getDataTransfersByDataFile"
#group "query"

##
## Variable(s)
##
#prompt "datafile; DataFile%"
#bind "datafile;LONG"
#prompt "includeDeleted;Include the deleted DataTransfers?;%;%|false|true"

##
## Request(s)
##
SELECT DATA_TRANSFER.*
FROM 
  DATA_TRANSFER
WHERE
  DATA_TRANSFER.DAF_ID= :datafile
#if ('$includeDeleted' == 'false')
  AND DAT_DELETED = 0
#fi
