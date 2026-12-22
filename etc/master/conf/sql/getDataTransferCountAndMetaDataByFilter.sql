##
## References
##
#menu "ECpdsBase"
#name "getDataTransferCountAndMetaDataByFilter"
#group "select"

##
## Variable(s)
##
#prompt "destination;Destination Name;%"
#bind "destination;STRING"
#prompt "countBy;The attribute of which to show the count;%;%|status|status2|target|target2|stream|stream2"
#prompt "target;Diss Stream;%"
#bind "target;STRING"
#prompt "stream;Data Stream;%"
#bind "stream;STRING"
#prompt "time;Time;%"
#bind "time;STRING"
#prompt "status; Status;%"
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
#prompt "metadata;Rules on the metadata of the data files;%"
#bind "metadata;FRAGMENT"
#prompt "from;From which date;%;java.sql.Timestamp"
#bind "from;LONG"
#prompt "to;To what date;%;java.sql.Timestamp"
#bind "to;LONG"
#prompt "privilegedUser;Can see everything?;%;%|true|false"
#prompt "scheduledBefore;Count files scheduled before this date;%;java.sql.Timestamp"
#bind "scheduledBefore;LONG"

##
## Request(s)
##
#if ('$countBy' == 'status')
SELECT COUNT(DAT_ID) AS COUNT, STA_CODE AS NAME
#fi
#if ('$countBy' == 'status2')
SELECT COUNT(DAT_ID) AS COUNT, STA_CODE AS NAME, SUM(DAT_SIZE) AS SIZE
#fi
#if ('$countBy' == 'target')
SELECT COUNT(DAT_ID) AS COUNT, DAF_META_TARGET AS NAME
#fi
#if ('$countBy' == 'target2')
SELECT COUNT(DAT_ID) AS COUNT, DAF_META_TARGET AS NAME, SUM(DAT_SIZE) AS SIZE
#fi
#if ('$countBy' == 'stream')
SELECT COUNT(DAT_ID) AS COUNT, concat(DAF_META_TIME,'-',DAF_META_STREAM) AS NAME
#fi
#if ('$countBy' == 'stream2')
SELECT COUNT(DAT_ID) AS COUNT, concat(DAF_META_TIME,'-',DAF_META_STREAM) AS NAME, SUM(DAT_SIZE) AS SIZE
#fi
FROM
	DATA_TRANSFER DT USE INDEX(destinationFilters)
#if $("$countBy".startsWith("target") || "$countBy".startsWith("stream") || "$target" != "All" || "$stream" != "All" || "$time" != "All" || "$datafile" == "yes")
	, DATA_FILE DF
#fi
WHERE
	DES_NAME =:destination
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
#if $("$countBy".startsWith("target") || "$countBy".startsWith("stream") || "$target" != "All" || "$stream" != "All" || "$time" != "All" || "$datafile" == "yes")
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
	:metadata
#if ('$target' != 'All')
	AND DAF_META_TARGET = :target
#fi
#if ('$stream' != 'All')
	AND concat(DAF_META_TIME,'-',DAF_META_STREAM) = :stream
#fi
#if ('$time' != 'All')
	AND DAF_META_TIME = :time
#fi
#if ('$countBy' == 'status')
GROUP BY
	STA_CODE
ORDER BY
	STA_CODE;
#fi
#if ('$countBy' == 'status2')
GROUP BY
	STA_CODE
ORDER BY
	STA_CODE;
#fi
#if ('$countBy' == 'stream')
GROUP BY
	DAF_META_TIME,DAF_META_STREAM
ORDER BY
	DAF_META_STREAM,DAF_META_TIME
#fi
#if ('$countBy' == 'stream2')
GROUP BY
	DAF_META_TIME,DAF_META_STREAM
ORDER BY
	DAF_META_STREAM,DAF_META_TIME
#fi
#if ('$countBy' == 'target')
GROUP BY
	DAF_META_TARGET
ORDER BY
	DAF_META_TARGET
#fi
#if ('$countBy' == 'target2')
GROUP BY
	DAF_META_TARGET
ORDER BY
	DAF_META_TARGET
#fi
