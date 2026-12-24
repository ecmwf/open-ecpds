##
## References
##
#menu "ECpdsBase"
#name "getTransferTraceByDataTransferId"
#group "query"

##
## Variable(s)
##
#prompt "datId;Data Transfer ID;%"
#bind "datId;LONG"

##
## Request(s)
##
SELECT TRT_ID, DAT_ID, HOS_NAME, DES_NAME, TRS_NAME, TRT_TIME, TRT_PROTOCOL, TRT_ERROR, TRT_TEXT
  FROM TRANSFER_TRACE
 WHERE DAT_ID = :datId
 ORDER BY TRT_TIME DESC
 LIMIT 20
