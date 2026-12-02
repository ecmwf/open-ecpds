#menu "ECpdsBase"
#name "getOperationalDestination"
#group "select"
#timeout "3"
#prompt "destination;Authorized destination;;"
#bind "destination;STRING"
SELECT DES_ACTIVE,STA_CODE FROM DESTINATION WHERE DES_NAME=:destination LIMIT 1
