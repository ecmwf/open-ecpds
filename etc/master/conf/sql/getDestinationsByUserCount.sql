##
## References
##
#menu "ECpdsBase"
#name "getDestinationsByUserCount"
#group "count"

##
## Variable(s)
##
#prompt "uid;Get Destination count for a given user;%"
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
SELECT COUNT(*)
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
