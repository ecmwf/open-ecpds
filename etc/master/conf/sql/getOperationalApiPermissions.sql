#menu "ECpdsBase"
#name "getOperationalApiPermissions"
#group "select"
#timeout "5"
#prompt "client;API client;;"
#bind "client;STRING"
SELECT APP_PATTERN
FROM API_PERMISSION
WHERE APU_ID=:client
ORDER BY APP_PATTERN
LIMIT 201
