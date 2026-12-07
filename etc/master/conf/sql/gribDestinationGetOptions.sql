#menu "ECpdsBase"
#name "gribDestinationGetOptions"
#group "select"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT DES_DATA FROM DESTINATION WHERE DES_NAME=:destination
