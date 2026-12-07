#menu "ECpdsBase"
#name "gribSnapshotDeleteStaged"
#group "update"
#prompt "id;Generation identifier;;"
#bind "id;STRING"
UPDATE GRIB_SNAPSHOT SET GSP_EXPIRY=0 WHERE GSP_ID=:id AND GSP_READY=0
