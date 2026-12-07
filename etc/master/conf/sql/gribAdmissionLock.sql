#menu "ECpdsBase"
#name "gribAdmissionLock"
#group "select"
#prompt "destination;Destination;;"
#prompt "target;Target;;"
#bind "destination;STRING"
#bind "target;STRING"
SELECT GDS_ENABLED, CAST(:target AS CHAR CHARACTER SET latin1) COLLATE latin1_swedish_ci LIKE '%.index'
FROM GRIB_DESTINATION WHERE DES_NAME=:destination LOCK IN SHARE MODE
