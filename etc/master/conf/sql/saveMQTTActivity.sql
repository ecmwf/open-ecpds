#menu "ECpdsBase"
#name "saveMQTTActivity"
#group "update"
#timeout "5"
#prompt "owner;Raw UTF-8 Master identity;;"
#bind "owner;STRING"
#prompt "id;Publication identifier;;long"
#bind "id;LONG"
#prompt "updatedAt;Last change in milliseconds;;long"
#bind "updatedAt;LONG"
#prompt "expiresAt;Expiry in milliseconds;;long"
#bind "expiresAt;LONG"
#prompt "payload;Raw UTF-8 metadata JSON;;"
#bind "payload;STRING"
INSERT INTO MQTT_ACTIVITY (MQA_OWNER, MQA_ID, MQA_UPDATED_AT, MQA_EXPIRES_AT, MQA_PAYLOAD)
 VALUES (:owner, :id, :updatedAt, :expiresAt, :payload)
 ON DUPLICATE KEY UPDATE MQA_UPDATED_AT=VALUES(MQA_UPDATED_AT), MQA_EXPIRES_AT=VALUES(MQA_EXPIRES_AT), MQA_PAYLOAD=VALUES(MQA_PAYLOAD)
