#menu "ECpdsBase"
#name "getOperationalEvents"
#group "select"
#timeout "5"
#prompt "owner;Raw UTF-8 Master journal owner;;"
#bind "owner;STRING"
#prompt "limit;Maximum number of events;;"
#bind "limit;INTEGER"
SELECT OEV_ID, OEV_PAYLOAD FROM OPERATIONAL_EVENT
 WHERE OEV_OWNER=:owner ORDER BY OEV_SEQUENCE LIMIT :limit
