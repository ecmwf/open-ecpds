#menu "ECpdsBase"
#name "gribSnapshotLatest"
#group "select"
#prompt "destination;Destination;;"
#prompt "transfer;Transfer identifier;;"
#prompt "file;File identifier;;"
#prompt "instance;File instance;;"
#prompt "now;Current time;;"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
#bind "now;LONG"
SELECT s.GSP_ID FROM GRIB_SNAPSHOT_HEAD h JOIN GRIB_SNAPSHOT s ON s.GSP_ID=h.GSP_ID
WHERE h.DES_NAME=:destination AND h.DAT_ID=:transfer AND h.DAF_ID=:file
  AND h.GSP_INSTANCE=:instance AND s.GSP_READY=1 AND s.GSP_EXPIRY>:now AND s.GSP_MOVER IS NOT NULL AND s.GSP_MOVER<>''
  AND s.GSP_ARTIFACT IS NOT NULL AND s.GSP_ARTIFACT<>'' AND s.GSP_DEFINITIONS_SHA256 IS NOT NULL
