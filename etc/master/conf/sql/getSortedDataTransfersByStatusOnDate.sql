##
## References
##
#menu "ECpdsBase"
#name "getSortedDataTransfersByStatusOnDate"
#group "select"

##
## Variable(s)
##
#prompt "status;Which status;%"
#bind "status;STRING"
#prompt "datafile;Datafile;no;no|yes"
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
#prompt "mover;Mover;%"
#bind "mover;FRAGMENT"
#prompt "method;Method;%"
#bind "method;STRING"
#prompt "fromDate;From date;%;java.sql.Timestamp"
#bind "fromDate;LONG"
#prompt "toDate;To date;%;java.sql.Timestamp"
#bind "toDate;LONG"
#prompt "sort;Column;%;%|0|1|2|3|4|5|6|7"
#prompt "order;Ordering (Descending=2,Ascending=1);%;%|1|2"
#prompt "start;Start column;%"
#bind "start;INTEGER"
#prompt "length;Column length;%"
#bind "length;INTEGER"
#prompt "type;Destination type list fragment;;"
#bind "type;FRAGMENT"
#prompt "typeFilter;Select by type filter;;java.lang.String"

##
## Request(s)
##
SELECT SQL_CALC_FOUND_ROWS DAT_ID, DT.DAF_ID, DES_NAME, HOS_NAME, TRS_NAME, DAT_SIZE, DAT_TIME_STEP, DAT_TARGET, CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END AS DAT_DELIVERED_NAME, STA_CODE, DAT_FAILED_TIME,
  DAT_USER_STATUS, DAT_SENT, DAT_DURATION, DAT_DELETED, DAT_PRIORITY, DAT_SCHEDULED_TIME, DAT_RETRY_TIME, DAT_QUEUE_TIME, DAT_START_TIME,
  DAT_FINISH_TIME
FROM
  DATA_TRANSFER DT USE INDEX (DATA_TRANSFER_DAT_TIME_BASE_IDX)
#if $("$datafile" == "yes")
	, DATA_FILE DF
#fi
WHERE
  DAT_TIME_BASE >= :fromDate
  AND DAT_TIME_BASE < :toDate
#if $("$datafile" == "yes")
	AND DT.DAF_ID = DF.DAF_ID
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
	:mover
#if ('$method' != '')
	AND HOS_NAME IN (SELECT HOS_NAME FROM HOST WHERE TME_NAME LIKE :method)
#fi
#if ('$status' != 'All')
  AND STA_CODE = :status
#fi
#if ('$typeFilter' != '')
  AND DES_NAME IN (SELECT DES_NAME FROM DESTINATION WHERE DES_TYPE in (:type))
#fi
#if ('$sort' == '0')
	ORDER BY DES_NAME
#fi
#if ('$sort' == '1')
	ORDER BY (HOS_NAME IS NULL), HOS_NAME
#fi
#if ('$sort' == '2')
	ORDER BY (DAT_SCHEDULED_TIME IS NULL), DAT_SCHEDULED_TIME
#fi
#if ('$sort' == '3')
	ORDER BY (DAT_TARGET IS NULL), DAT_TARGET
#fi
#if ('$sort' == '4')
	ORDER BY (DAT_SENT = '0'), (DAT_SENT/DAT_SIZE)
#fi
#if ('$sort' == '5')
	ORDER BY (DAT_SENT = '0'), (DAT_SENT/DAT_DURATION)
#fi
#if ('$sort' == '6')
	ORDER BY (DAT_PRIORITY IS NULL), DAT_PRIORITY
#fi
#if ('$sort' == '7')
	ORDER BY (CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END IS NULL), CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END
#fi
#if ('$order' == '1')
	ASC
#fi
#if ('$order' == '2')
	DESC
#fi
LIMIT :start,:length
