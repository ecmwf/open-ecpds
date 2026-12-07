#menu "ECpdsBase"
#name "gribSnapshotDeleteJobs"
#group "update"
#prompt "now;Current time;;"
#prompt "destination;Destination;;"
#prompt "transfer;Transfer;;"
#prompt "file;File;;"
#prompt "instance;Instance;;"
#bind "now;LONG"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
DELETE j FROM GRIB_SNAPSHOT_JOB j
LEFT JOIN DATA_TRANSFER t ON t.DAT_ID=j.DAT_ID AND t.DAF_ID=j.DAF_ID AND t.DES_NAME=j.DES_NAME
WHERE j.DES_NAME=:destination AND j.DAT_ID=:transfer AND j.DAF_ID=:file AND j.GSP_INSTANCE=:instance
  AND (t.DAT_ID IS NULL OR t.DAT_EXPIRY_TIME<=:now)
