#menu "ECpdsBase"
#name "getOperationalDataFileMetadata"
#group "select"
#timeout "3"
#prompt "file;Data file identifier;;"
#bind "file;LONG"
SELECT V.MEA_NAME,V.MEV_VALUE
FROM METADATA_VALUE V
WHERE V.DAF_ID=:file
ORDER BY V.MEA_NAME,V.MEV_ID
LIMIT 101
