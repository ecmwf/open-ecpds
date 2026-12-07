#menu "ECpdsBase"
#name "gribSnapshotBegin"
#group "update"
#prompt "id;Generation identifier;;"
#prompt "destination;Destination;;"
#prompt "transfer;Transfer identifier;;"
#prompt "file;File identifier;;"
#prompt "instance;File instance;;"
#prompt "sha256;Acquired SHA256;;"
#prompt "target;Source target;;"
#prompt "timeBase;Source time base;;"
#prompt "path;Frozen destination-relative path;;"
#prompt "expiry;Generation expiry;;"
#prompt "mover;Storage mover;;"
#bind "expiry;LONG"
#bind "mover;STRING"
#bind "id;STRING"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "file;LONG"
#bind "instance;INTEGER"
#bind "sha256;STRING"
#bind "target;STRING"
#bind "timeBase;LONG"
#bind "path;STRING"
INSERT INTO GRIB_SNAPSHOT (GSP_ID, DES_NAME, DAT_ID, DAF_ID, GSP_INSTANCE, GSP_TARGET, GSP_TIME_BASE, GSP_PATH, GSP_DES_TOKEN, GSP_SHA256, GSP_MOVER, GSP_EXPIRY, GSP_READY, GSP_SOURCE_SIZE, GSP_INDEX_SIZE)
SELECT :id, t.DES_NAME, t.DAT_ID, t.DAF_ID, COALESCE(f.DAF_FILE_INSTANCE, -1), t.DAT_TARGET, t.DAT_TIME_BASE, :path, g.GDS_TOKEN, :sha256, :mover, :expiry, 0, 0, 0
FROM DATA_TRANSFER t JOIN DATA_FILE f ON f.DAF_ID=t.DAF_ID
JOIN DESTINATION d ON d.DES_NAME=t.DES_NAME
JOIN GRIB_DESTINATION g ON g.DES_NAME=d.DES_NAME
WHERE t.DES_NAME=:destination AND t.DAT_ID=:transfer AND t.DAF_ID=:file
  AND COALESCE(f.DAF_FILE_INSTANCE, -1)=:instance AND CHAR_LENGTH(SUBSTRING_INDEX(f.DAF_CHECKSUM,'/',1))=71 AND CONVERT(SUBSTRING_INDEX(f.DAF_CHECKSUM,'/',1) USING ascii) COLLATE ascii_bin REGEXP '^sha256:[0-9a-f]{64}$' AND BINARY SUBSTRING_INDEX(f.DAF_CHECKSUM,'/',1)=BINARY CONCAT('sha256:',:sha256)
  AND BINARY f.DAF_GET_HOST=BINARY :mover AND COALESCE(t.DAT_EXPIRY_TIME,9223372036854775807)=:expiry
  AND t.DAT_TARGET=:target AND t.DAT_TIME_BASE=:timeBase
  AND g.GDS_ENABLED=1 AND t.DAT_DELETED=0 AND f.DAF_DOWNLOADED=1
  AND t.STA_CODE NOT IN ('INIT','SCHE','FETC','FAIL')
