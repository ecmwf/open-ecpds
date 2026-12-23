#menu "ECpdsBase"
#name "getOperationalApiClient"
#group "select"
#timeout "5"
#prompt "client;API client;;"
#bind "client;STRING"
SELECT APU_ID,APU_COMMENT,APU_ACTIVE,APU_CREATED,APU_LAST_USED,COU_ISO
FROM API_CLIENT
WHERE APU_ID=:client
