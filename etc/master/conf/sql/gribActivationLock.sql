#menu "ECpdsBase"
#name "gribActivationLock"
#group "select"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT GDS_ENABLED FROM GRIB_DESTINATION WHERE DES_NAME=:destination FOR UPDATE NOWAIT
