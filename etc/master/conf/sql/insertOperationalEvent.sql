#menu "ECpdsBase"
#name "insertOperationalEvent"
#group "update"
#timeout "5"
#prompt "owner;Raw UTF-8 Master journal owner;;"
#bind "owner;STRING"
#prompt "id;Event identifier;;"
#bind "id;STRING"
#prompt "payload;Raw UTF-8 event JSON;;"
#bind "payload;STRING"
INSERT INTO OPERATIONAL_EVENT (OEV_OWNER, OEV_ID, OEV_PAYLOAD)
 VALUES (:owner, :id, :payload)
