#menu "ECpdsBase"
#name "getApiEvents"
#group "select"
#timeout "10"

#prompt "withClient;Filter on a client (1) or not (0);0;%|0|1"
#prompt "client;Which API client to show;"
#bind "client;STRING"
#prompt "fromDate;From date;%;java.sql.Timestamp"
#bind "fromDate;LONG"
#prompt "toDate;To date;%;java.sql.Timestamp"
#bind "toDate;LONG"
#prompt "withSearch;Search (1) or not (0);0;%|0|1"
#prompt "search;Search string;"
#bind "search;STRING"
#prompt "orderBy;Column and direction;%;%|0A|0D|1A|1D|2A|2D|3A|3D"
#prompt "start;Start row;%"
#bind "start;INTEGER"
#prompt "length;Number of rows;%"
#bind "length;INTEGER"

SELECT
	SQL_CALC_FOUND_ROWS APE_ID,APU_ID,APE_SERVICE,APE_HOST,APE_DATE,APE_SUCCESS,APE_MESSAGE
FROM
	API_EVENT
WHERE
	APE_DATE >= :fromDate AND
	APE_DATE <= :toDate
#if ('$withClient' == '1')
	AND APU_ID = :client
#fi
#if ('$withSearch' == '1')
	AND (LOWER(APU_ID) LIKE LOWER(CONCAT('%', :search, '%'))
	OR LOWER(APE_SERVICE) LIKE LOWER(CONCAT('%', :search, '%'))
	OR LOWER(APE_HOST) LIKE LOWER(CONCAT('%', :search, '%'))
	OR LOWER(APE_MESSAGE) LIKE LOWER(CONCAT('%', :search, '%')))
#fi
#if ('$orderBy' == '0A')
	ORDER BY APE_DATE ASC, APE_ID ASC
#fi
#if ('$orderBy' == '0D')
	ORDER BY APE_DATE DESC, APE_ID DESC
#fi
#if ('$orderBy' == '1A')
	ORDER BY APU_ID ASC, APE_DATE ASC, APE_ID ASC
#fi
#if ('$orderBy' == '1D')
	ORDER BY APU_ID DESC, APE_DATE DESC, APE_ID DESC
#fi
#if ('$orderBy' == '2A')
	ORDER BY APE_SERVICE ASC, APE_DATE ASC, APE_ID ASC
#fi
#if ('$orderBy' == '2D')
	ORDER BY APE_SERVICE DESC, APE_DATE DESC, APE_ID DESC
#fi
#if ('$orderBy' == '3A')
	ORDER BY APE_HOST ASC, APE_DATE ASC, APE_ID ASC
#fi
#if ('$orderBy' == '3D')
	ORDER BY APE_HOST DESC, APE_DATE DESC, APE_ID DESC
#fi
LIMIT :start,:length
