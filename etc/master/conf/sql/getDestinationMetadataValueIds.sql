#menu "ECpdsBase"
#name "getDestinationMetadataValueIds"
#group "select"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT DMV_ID FROM DESTINATION_META_VALUE WHERE DES_NAME=:destination FOR UPDATE
