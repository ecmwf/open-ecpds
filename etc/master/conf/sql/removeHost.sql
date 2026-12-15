##
## References
##
#menu "ECpdsBase"
#name "removeHost"
#group "update"
#timeout "60"

##
## Variable(s)
##
#prompt "hostName;Host name;%"
#bind "hostName;LONG"

##
## Request(s)
##
## Atomic removal of the Host. The large history tables are detached before by
## detachHost (in chunks, one transaction each), the LOOP requests below are
## then only a final check which has nothing left to change. These are
## all indexed columns.
##
DELETE FROM ASSOCIATION
        WHERE HOS_NAME = :hostName;

DELETE FROM HOS_ECU
        WHERE HOS_NAME = :hostName;

LOOP 1000 UPDATE SCHEDULER_VALUE SET HOS_NAME = NULL
  WHERE HOS_NAME = :hostName LIMIT 1000;

LOOP 1000 UPDATE DATA_TRANSFER SET HOS_NAME = NULL
  WHERE HOS_NAME = :hostName LIMIT 1000;

LOOP 1000 UPDATE DATA_FILE SET HOS_NAME_FOR_ACQUISITION = NULL
  WHERE HOS_NAME_FOR_ACQUISITION = :hostName LIMIT 1000;

LOOP 1000 DELETE FROM TRANSFER_HISTORY
  WHERE HOS_NAME = :hostName LIMIT 1000;

UPDATE DESTINATION
  SET HOS_NAME_FOR_SOURCE = NULL
  WHERE HOS_NAME_FOR_SOURCE = :hostName;

UPDATE TRANSFER_GROUP
  SET HOS_NAME_FOR_BACKUP = NULL
  WHERE HOS_NAME_FOR_BACKUP = :hostName;

UPDATE TRANSFER_SERVER
  SET HOS_NAME_FOR_REPLICATION = NULL
  WHERE HOS_NAME_FOR_REPLICATION = :hostName;

DELETE FROM HOST_PASSWORD_APPROVAL_PROBE WHERE HOS_NAME = :hostName;
DELETE FROM HOST_PASSWORD_APPROVAL_CURRENT WHERE HOS_NAME = :hostName;
DELETE FROM HOST_PASSWORD_APPROVAL WHERE HOS_NAME = :hostName;
DELETE FROM HOST WHERE HOS_NAME = :hostName;
