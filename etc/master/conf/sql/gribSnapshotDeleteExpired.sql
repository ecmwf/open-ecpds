#menu "ECpdsBase"
#name "gribSnapshotDeleteExpired"
#group "update"
#prompt "now;Current time;;"
#bind "now;LONG"
DELETE FROM GRIB_SNAPSHOT WHERE GSP_EXPIRY<=:now
LIMIT 128
