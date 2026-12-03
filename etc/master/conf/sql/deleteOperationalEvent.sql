#menu "ECpdsBase"
#name "deleteOperationalEvent"
#group "update"
#timeout "5"
#prompt "owner;Raw UTF-8 Master journal owner;;"
#bind "owner;STRING"
#prompt "id;Event identifier;;"
#bind "id;STRING"
DELETE FROM OPERATIONAL_EVENT
 WHERE OEV_OWNER=:owner AND OEV_ID=:id
