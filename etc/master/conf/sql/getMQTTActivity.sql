#menu "ECpdsBase"
#name "getMQTTActivity"
#group "select"
#timeout "5"
#prompt "owner;Raw UTF-8 Master identity;;"
#bind "owner;STRING"
#prompt "limit;Maximum retained publications;;"
#bind "limit;INTEGER"
SELECT MQA_PAYLOAD FROM MQTT_ACTIVITY
 WHERE MQA_OWNER=:owner
 ORDER BY MQA_UPDATED_AT DESC, MQA_ID DESC LIMIT :limit
