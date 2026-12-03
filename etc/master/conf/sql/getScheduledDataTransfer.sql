##
## References
##
#menu "ECpdsBase"
#name "getScheduledDataTransfer"
#group "query"

##
## Variable(s)
##
#prompt "uniqueKey;Unique key;%"
#bind "uniqueKey;STRING"
#prompt "destination;Destination name;%"
#bind "destination;STRING"

##
## Request(s)
##
SELECT DATA_TRANSFER.*
FROM
  DATA_TRANSFER
WHERE
  DAT_UNIQUE_KEY = :uniqueKey
  AND (NOT (DAT_DELETED<>0))
  AND (
    DES_NAME = :destination
    OR DES_NAME IN (SELECT DES_NAME FROM ALIAS WHERE ALI_DES_NAME = :destination))
