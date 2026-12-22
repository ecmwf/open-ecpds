##
## References
##
#menu "ECpdsBase"
#name "getDataTransfersByFilter"
#group "select"

##
## Variable(s)
##
#prompt "destination;Destination;%"
#bind "destination;STRING"
#prompt "target;Diss Stream;%"
#bind "target;STRING"
#prompt "stream;Data Stream;%"
#bind "stream;STRING"
#prompt "status;Status;%"
#bind "status;STRING"
#prompt "privilegedUser;Can see everything?;%;%|false|true"
#prompt "scheduledBefore;Count files scheduled before this date;%;java.sql.Timestamp"
#bind "scheduledBefore;LONG"
#prompt "fileName;File Name;%"
#bind "fileName;FRAGMENT"
#prompt "source;Source;%"
#bind "source;FRAGMENT"
#prompt "ts;Time Step;%"
#bind "ts;FRAGMENT"
#prompt "priority;Priority;%"
#bind "priority;FRAGMENT"
#prompt "checksum;Checksum;%"
#bind "checksum;FRAGMENT"
#prompt "groupby;Group By;%"
#bind "groupby;FRAGMENT"
#prompt "identity;Identity;%"
#bind "identity;FRAGMENT"
#prompt "size;Size;%"
#bind "size;FRAGMENT"
#prompt "replicated;Replicated;%"
#bind "replicated;FRAGMENT"
#prompt "asap;Asap;%"
#bind "asap;FRAGMENT"
#prompt "event;Event;%"
#bind "event;FRAGMENT"
#prompt "deleted;Deleted;%"
#bind "deleted;FRAGMENT"
#prompt "expired;Expired;%"
#bind "expired;FRAGMENT"
#prompt "proxy;Proxy;%"
#bind "proxy;FRAGMENT"
#prompt "from;From which date;%;java.sql.Timestamp"
#bind "from;LONG"
#prompt "to;To what date;%;java.sql.Timestamp"
#bind "to;LONG"

##
## Request(s)
##
SELECT SQL_CALC_FOUND_ROWS DF.DAF_ID, DAF_ORIGINAL, DAT_SIZE, DAT_TIME_STEP, DAT_ID, DES_NAME, HOS_NAME, TRS_NAME, DAT_TARGET, CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END AS DAT_DELIVERED_NAME, STA_CODE,
  DAT_USER_STATUS, DAT_SENT, DAT_DURATION, DAT_PRIORITY, DAT_SCHEDULED_TIME, DAT_START_TIME, DAT_RETRY_TIME, DAT_QUEUE_TIME,
  DAT_DELETED,DAT_REPLICATED,HOS_NAME_BACKUP,HOS_NAME_PROXY,DAT_EXPIRY_TIME,DAT_FINISH_TIME,DAT_FAILED_TIME
FROM
	DATA_TRANSFER DT USE INDEX(destinationFilters), DATA_FILE DF
WHERE
	DES_NAME = :destination
#if ('$from' != '0')
	AND DAT_TIME_BASE >= :from
#fi
#if ('$to' != '9223372036854775807')
	AND DAT_TIME_BASE < :to
#fi
#if ('$privilegedUser' == 'false')
	AND (DAT_SCHEDULED_TIME <= :scheduledBefore OR DAT_ASAP = 1)
#fi
#if ('$status' != 'All')
	AND STA_CODE = :status
#fi
	AND DT.DAF_ID = DF.DAF_ID
#if ('$target' != 'All')
	AND DAF_META_TARGET = :target
#fi
#if ('$stream' != 'All')
	AND concat(DAF_META_TIME,'-',DAF_META_STREAM) = :stream
#fi
	:fileName
	:source
	:ts
	:priority
	:checksum
	:groupby
	:identity
	:size
	:replicated
	:asap
	:event
	:deleted
	:expired
	:proxy
