#menu "ECpdsBase"
#name "gribSnapshotTransferPage"
#group "select"
#prompt "after;Last scanned transfer;;"
#bind "after;LONG"
SELECT DAT_ID FROM DATA_TRANSFER FORCE INDEX (PRIMARY)
WHERE DAT_ID>:after ORDER BY DAT_ID LIMIT 512
