##
## References
##
#menu "ECpdsBase"
#name "getSortedTransferHistoryPerDataTransfer"
#group "select"

##
## Variable(s)
##
#prompt "id;What Data Transfer?;%"
#bind "id;LONG"
#prompt "afterScheduleTime; Privileged user?;%;%|true|false"
#prompt "sort; Column;%;%|0|1|2|3"
#prompt "order; Ordering (Descending=2,Ascending=1);%;%|1|2"
#prompt "start; Start column;%"
#bind "start;INTEGER"
#prompt "length; Column length;%"
#bind "length;INTEGER"

##
## Request(s)
##
SELECT SQL_CALC_FOUND_ROWS TRH.*
FROM
  TRANSFER_HISTORY TRH
#if ('$afterScheduleTime' == 'true')
  ,DATA_TRANSFER DAT
#fi
WHERE
  TRH.DAT_ID = :id
#if ('$afterScheduleTime' == 'true')
  AND TRH.DAT_ID = DAT.DAT_ID
  AND TRH_TIME > DAT_SCHEDULED_TIME
#fi
#if ('$sort' == '0')
	ORDER BY TRH_ERROR
#fi
#if ('$sort' == '1')
	ORDER BY TRH_TIME
#fi
#if ('$sort' == '2')
	ORDER BY TRH.STA_CODE
#fi
#if ('$sort' == '3')
	ORDER BY (TRH.HOS_NAME IS NULL), TRH.HOS_NAME
#fi
#if ('$order' == '1')
	ASC, TRH_ID ASC
#fi
#if ('$order' == '2')
	DESC, TRH_ID DESC
#fi
LIMIT :start,:length
