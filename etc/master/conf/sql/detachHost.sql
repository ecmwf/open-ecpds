##
## References
##
#menu "ECpdsBase"
#name "detachHost"
#group "update"
#timeout "300"

##
## Variable(s)
##
#prompt "hostName;Host name;%"
#bind "hostName;LONG"

##
## Request(s)
##
## Detaches the Host from the large history tables, in small chunks which are
## committed one by one: an old Host can be referenced by millions of rows, and
## this must not be done in one single transaction (it would hold the locks of
## all these rows and block the Scheduler until the end). This is done before
## the atomic removeHost request, which repeats the same statements (they are
## idempotent and have nothing left to change by then) and removes the Host.
##
## Only indexed columns are used here, on purpose: DATA_TRANSFER is very large and
## very active, and a statement without index would scan it (and may lock the
## rows it scans) whenever a user deletes a Host. DATA_TRANSFER.HOS_NAME_BACKUP,
## HOS_NAME_PROXY and the CHANGE_LOG entries of the Host have no index and no
## foreign key: they are left untouched, they only describe finished work.
##
LOOP 1000 UPDATE SCHEDULER_VALUE SET HOS_NAME = NULL
  WHERE HOS_NAME = :hostName LIMIT 1000;

LOOP 1000 UPDATE DATA_TRANSFER SET HOS_NAME = NULL
  WHERE HOS_NAME = :hostName LIMIT 1000;

LOOP 1000 UPDATE DATA_FILE SET HOS_NAME_FOR_ACQUISITION = NULL
  WHERE HOS_NAME_FOR_ACQUISITION = :hostName LIMIT 1000;

LOOP 1000 DELETE FROM TRANSFER_HISTORY
  WHERE HOS_NAME = :hostName LIMIT 1000;
