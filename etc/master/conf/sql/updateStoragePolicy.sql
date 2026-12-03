##
## References
##
#menu "ECpdsBase"
#name "updateStoragePolicy"
#group "update"

##
## Variable(s)
##
#prompt "name;Name;;"
#bind "name;STRING"
#prompt "comment;Comment;;"
#bind "comment;STRING"
#prompt "active;Active;;"
#bind "active;BOOLEAN"
#prompt "mode;Mode;;"
#bind "mode;STRING"
#prompt "destinations;Destinations;;"
#bind "destinations;STRING"
#prompt "types;Destination types;;"
#bind "types;STRING"
#prompt "groups;Transfer groups;;"
#bind "groups;STRING"
#prompt "pattern;File pattern;;"
#bind "pattern;STRING"
#prompt "window;Requeue window (ms);;"
#bind "window;LONG"
#prompt "restart;Restart window on requeue;;"
#bind "restart;BOOLEAN"
#prompt "dropReplicas;Drop replicas;;"
#bind "dropReplicas;BOOLEAN"
#prompt "dropDelay;Drop replicas after (ms);;"
#bind "dropDelay;LONG"
#prompt "minimumRetention;Minimum replica retention (ms);;"
#bind "minimumRetention;LONG"
#prompt "extraGrace;Extra grace (ms);;"
#bind "extraGrace;LONG"
#prompt "lazyDelay;Lazy replication delay (ms);;"
#bind "lazyDelay;LONG"
#prompt "highWatermark;High watermark (%);;"
#bind "highWatermark;INTEGER"
#prompt "lowWatermark;Low watermark (%);;"
#bind "lowWatermark;INTEGER"
#prompt "user;User;;"
#bind "user;STRING"
##
## Request(s)
##
UPDATE STORAGE_POLICY SET SPO_COMMENT=:comment, SPO_ACTIVE=:active, SPO_MODE=:mode,
 SPO_DESTINATIONS=:destinations, SPO_DESTINATION_TYPES=:types, SPO_TRANSFER_GROUPS=:groups,
 SPO_FILE_PATTERN=:pattern, SPO_REQUEUE_WINDOW_MS=:window, SPO_RESTART_ON_REQUEUE=:restart,
 SPO_DROP_REPLICAS=:dropReplicas, SPO_DROP_REPLICAS_AFTER_MS=:dropDelay,
 SPO_MIN_RETENTION_MS=:minimumRetention, SPO_GRACE_MS=:extraGrace, SPO_LAZY_REPLICATION_MS=:lazyDelay,
 SPO_HIGH_WATERMARK=:highWatermark, SPO_LOW_WATERMARK=:lowWatermark,
 SPO_UPDATED_AT=NOW(), SPO_UPDATED_BY=:user
 WHERE SPO_NAME=:name
