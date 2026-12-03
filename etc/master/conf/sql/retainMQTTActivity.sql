#menu "ECpdsBase"
#name "retainMQTTActivity"
#group "update"
#timeout "5"
#prompt "owner;Raw UTF-8 Master identity;;"
#bind "owner;STRING"
#prompt "cutoff;Oldest retained timestamp in milliseconds;;long"
#bind "cutoff;LONG"
#prompt "ids;Retention-list predicate fragment;;"
#bind "ids;FRAGMENT"
#prompt "empty;Empty snapshot;;int"
#bind "empty;INTEGER"
DELETE FROM MQTT_ACTIVITY
 WHERE MQA_OWNER=:owner
 AND (MQA_UPDATED_AT < :cutoff OR :empty=1 OR (:ids))
