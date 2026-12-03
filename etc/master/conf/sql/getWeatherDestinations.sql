##
## References
##
#menu "ECpdsBase"
#name "getWeatherDestinations"
#group "select"

##
## Variable(s)
##
#prompt "hosts;Quoted Host identifiers (collection);%"
#bind "hosts;LONG_LIST"
#prompt "cursor;Destination cursor;%"
#bind "cursor;STRING"

##
## Request(s)
##
SELECT DISTINCT DES_NAME FROM ASSOCIATION FORCE INDEX (HOS_NAME)
WHERE HOS_NAME IN (:hosts) AND DES_NAME > :cursor
ORDER BY DES_NAME LIMIT 101
