##
## References
##
#menu "ECpdsBase"
#name "getDataTransfersByTransferServer"
#group "query"

##
## Variable(s)
##
#prompt "transferServer;Which transfer server;%"
#bind "transferServer;STRING"

##
## Request(s)
##
SELECT DAT.* 
FROM
  DATA_TRANSFER DAT
WHERE
  TRS_NAME = :transferServer
