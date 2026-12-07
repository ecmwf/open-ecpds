#menu "ECpdsBase"
#name "gribSnapshotFinishJob"
#group "update"
#prompt "destination;Destination;;"
#prompt "transfer;Transfer identifier;;"
#prompt "file;File identifier;;"
#prompt "instance;File instance;;"
#prompt "revision;Job revision;;"
#prompt "next;Next attempt;;"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
#bind "revision;LONG"
#bind "next;LONG"
UPDATE GRIB_SNAPSHOT_JOB SET GJB_NEXT=:next
WHERE DES_NAME=:destination AND DAT_ID=:transfer AND DAF_ID=:file AND GSP_INSTANCE=:instance
  AND GJB_REVISION=:revision
