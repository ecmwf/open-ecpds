#menu "ECpdsBase"
#name "discardOperationalEvents"
#group "update"
#timeout "5"
#prompt "owner;Raw UTF-8 Master journal owner;;"
#bind "owner;STRING"
DELETE FROM OPERATIONAL_EVENT
 WHERE OEV_OWNER=:owner
