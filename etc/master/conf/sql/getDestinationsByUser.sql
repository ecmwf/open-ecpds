##
## References
##
#menu "ECpdsBase"
#name "getDestinationsByUser"
#group "query"

##
## Variable(s)
##
#prompt "uid;Get Destinations for a given user;%"
#bind "uid;STRING"
#prompt "name;Destination;%"
#bind "name;FRAGMENT"
#prompt "comment;Destination comment;%"
#bind "comment;FRAGMENT"
#prompt "country;Country name or iso;%"
#bind "country;FRAGMENT"
#prompt "options;Properties and JavaScript;%"
#bind "options;FRAGMENT"
#prompt "enabled;Enabled;%"
#bind "enabled;FRAGMENT"
#prompt "monitor;Monitor;%"
#bind "monitor;FRAGMENT"
#prompt "backup;Backup;%"
#bind "backup;FRAGMENT"
#prompt "forceProxy;Force Proxy;%"
#bind "forceProxy;FRAGMENT"
#prompt "fromToAliases;From To Aliases;%;%|all|All|to|from"
#prompt "orderColumn;Order column index;1;1|0|2|3|4|5|6|7|8|9"
#prompt "ascending;Sort direction ascending;true;true|false"
#prompt "start;Start offset;0"
#bind "start;INTEGER"
#prompt "length;Page length;-1"
#bind "length;INTEGER"
#prompt "status;Select by status;%"
#bind "status;STRING"
#prompt "type;Destination type list fragment;;"
#bind "type;FRAGMENT"
#prompt "typeFilter;Select by type filter;;java.lang.String"
#prompt "filter;Select by filter;%"
#bind "filter;STRING"

##
## Request(s)
##
SELECT DESTINATION.*
FROM
  DESTINATION,COUNTRY
WHERE
  DESTINATION.COU_ISO = COUNTRY.COU_ISO
  AND CONCAT('/do/transfer/destination/',DES_NAME)
    IN (SELECT URL_NAME FROM WEU_CAT,CAT_URL WHERE WEU_ID = :uid and WEU_CAT.CAT_ID=CAT_URL.CAT_ID)
  :name
  :comment
  :country
  :options
  :enabled
  :monitor
  :backup
  :forceProxy
#if ('$status' != 'All Status')
  AND STA_CODE = :status
#fi
#if ('$typeFilter' != '')
  AND  DES_TYPE IN (:type)
#fi
#if ('$filter' != 'All')
  AND DES_FILTER_NAME = :filter
#fi
#if ('$fromToAliases' == 'to')
  AND DESTINATION.DES_NAME IN (SELECT ALIAS.DES_NAME FROM ALIAS)
#fi
#if ('$fromToAliases' == 'from')
  AND DESTINATION.DES_NAME IN (SELECT ALIAS.ALI_DES_NAME FROM ALIAS)
#fi
#if ('$orderColumn' == '0')
  ORDER BY COU_ISO
#fi
#if ('$orderColumn' == '1')
  ORDER BY DES_NAME
#fi
#if ('$orderColumn' == '2')
  ORDER BY DES_NAME
#fi
#if ('$orderColumn' == '3')
  ORDER BY STA_CODE
#fi
#if ('$orderColumn' == '4')
  ORDER BY (SELECT COUNT(*) FROM ALIAS WHERE ALIAS.ALI_DES_NAME = DESTINATION.DES_NAME)
#fi
#if ('$orderColumn' == '5')
  ORDER BY DES_TYPE
#fi
#if ('$orderColumn' == '6')
  ORDER BY DES_FILTER_NAME
#fi
#if ('$orderColumn' == '7')
  ORDER BY DES_ACTIVE
#fi
#if ('$orderColumn' == '8')
  ORDER BY DES_ACQUISITION
#fi
#if ('$orderColumn' == '9')
  ORDER BY DES_MONITOR
#fi
#if ('$ascending' == 'true')
  ASC
#fi
#if ('$ascending' == 'false')
  DESC
#fi
#if ('$length' != '-1')
LIMIT :start,:length
#fi
