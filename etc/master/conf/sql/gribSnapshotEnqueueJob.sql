#menu "ECpdsBase"
#name "gribSnapshotEnqueueJob"
#group "update"
#prompt "destination;Destination;;"
#prompt "transfer;Transfer identifier;;"
#prompt "file;File identifier;;"
#prompt "instance;File instance;;"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
INSERT INTO GRIB_SNAPSHOT_JOB (DES_NAME,DAT_ID,DAF_ID,GSP_INSTANCE,GJB_REVISION,GJB_NEXT)
SELECT t.DES_NAME,t.DAT_ID,t.DAF_ID,COALESCE(f.DAF_FILE_INSTANCE,-1),1,0
FROM DATA_TRANSFER t JOIN DATA_FILE f ON f.DAF_ID=t.DAF_ID
JOIN DESTINATION d ON d.DES_NAME=t.DES_NAME
JOIN GRIB_DESTINATION g ON g.DES_NAME=d.DES_NAME
WHERE t.DES_NAME=:destination AND t.DAT_ID=:transfer AND t.DAF_ID=:file
  AND COALESCE(f.DAF_FILE_INSTANCE,-1)=:instance AND g.GDS_ENABLED=1 AND t.DAT_DELETED=0
  AND (t.DAT_TARGET LIKE '%.grib' OR t.DAT_TARGET LIKE '%.grib2')
ON DUPLICATE KEY UPDATE GJB_REVISION=GJB_REVISION+1,GJB_NEXT=0
