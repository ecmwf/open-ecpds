#menu "ECpdsBase"
#name "lockHostPasswordStoppedDestination"
#group "select"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT DES_NAME FROM DESTINATION
WHERE DES_NAME=:destination AND STA_CODE='STOP'
FOR UPDATE
