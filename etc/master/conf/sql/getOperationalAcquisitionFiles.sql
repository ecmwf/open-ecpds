#menu "ECpdsBase"
#name "getOperationalAcquisitionFiles"
#group "select"
#timeout "5"
#prompt "host;Acquisition host identifier;;"
#prompt "limit;Number of files;;"
#bind "host;LONG"
#bind "limit;INTEGER"
SELECT DAF_ID, DAF_ORIGINAL, DAF_SIZE, DAF_TIME_BASE, DAF_TIME_FILE, DAF_DELETED, DAF_GET_HOST, DAF_GET_TIME,
  DAF_GET_DURATION, DAF_GET_COMPLETE_DURATION, TRG_NAME
FROM DATA_FILE
WHERE HOS_NAME_FOR_ACQUISITION = :host
ORDER BY DAF_ID DESC
LIMIT :limit
