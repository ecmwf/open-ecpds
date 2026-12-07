#menu "ECpdsBase"
#name "gribSnapshotJobPage"
#group "select"
#prompt "destination;Last scanned destination;;"
#prompt "transfer;Last scanned transfer;;"
#prompt "file;Last scanned file;;"
#prompt "instance;Last scanned instance;;"
#prompt "now;Current time;;"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
#bind "now;LONG"
SELECT j.DES_NAME,j.DAT_ID,j.DAF_ID,j.GSP_INSTANCE,
  (t.DAT_ID IS NULL OR t.DAT_EXPIRY_TIME<=:now)
FROM GRIB_SNAPSHOT_JOB j FORCE INDEX (PRIMARY)
LEFT JOIN DATA_TRANSFER t ON t.DAT_ID=j.DAT_ID AND t.DAF_ID=j.DAF_ID AND t.DES_NAME=j.DES_NAME
WHERE j.DES_NAME>:destination
  OR (j.DES_NAME=:destination AND j.DAT_ID>:transfer)
  OR (j.DES_NAME=:destination AND j.DAT_ID=:transfer AND j.DAF_ID>:file)
  OR (j.DES_NAME=:destination AND j.DAT_ID=:transfer AND j.DAF_ID=:file AND j.GSP_INSTANCE>:instance)
ORDER BY j.DES_NAME,j.DAT_ID,j.DAF_ID,j.GSP_INSTANCE LIMIT 128
