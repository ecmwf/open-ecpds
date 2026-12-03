#menu "ECpdsBase"
#name "getDataTransferDestinationsByIds"
#group "select"
#prompt "ids;Data transfer ids (collection);;"
#bind "ids;LONG_LIST"
SELECT transfer.DAT_ID, transfer.DES_NAME
FROM DATA_TRANSFER transfer
WHERE transfer.DAT_ID IN (:ids)
