##
## References
##
#menu "ECpdsBase"
#name "insertStoragePolicy"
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
INSERT INTO STORAGE_POLICY (SPO_NAME, SPO_COMMENT, SPO_ACTIVE, SPO_MODE, SPO_ORDER, SPO_DESTINATIONS,
 SPO_DESTINATION_TYPES, SPO_TRANSFER_GROUPS, SPO_FILE_PATTERN, SPO_REQUEUE_WINDOW_MS, SPO_RESTART_ON_REQUEUE,
 SPO_DROP_REPLICAS, SPO_DROP_REPLICAS_AFTER_MS, SPO_MIN_RETENTION_MS, SPO_GRACE_MS,
 SPO_LAZY_REPLICATION_MS, SPO_HIGH_WATERMARK, SPO_LOW_WATERMARK, SPO_UPDATED_AT, SPO_UPDATED_BY)
 SELECT :name, :comment, :active, :mode, COALESCE(MAX(SPO_ORDER), 0) + 10, :destinations, :types,
 :groups, :pattern, :window, :restart, :dropReplicas, :dropDelay, :minimumRetention, :extraGrace,
 :lazyDelay, :highWatermark, :lowWatermark, NOW(), :user FROM STORAGE_POLICY
