#menu "ECpdsBase"
#name "lockHostPasswordGrantDestination"
#group "select"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT DES_NAME FROM DESTINATION WHERE DES_NAME=:destination FOR UPDATE
