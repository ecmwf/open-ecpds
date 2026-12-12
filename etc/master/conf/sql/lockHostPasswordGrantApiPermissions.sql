#menu "ECpdsBase"
#name "lockHostPasswordGrantApiPermissions"
#group "select"
#timeout "5"
#prompt "client;Client;;"
#bind "client;STRING"
SELECT APP_PATTERN FROM API_PERMISSION WHERE APU_ID=:client FOR UPDATE
