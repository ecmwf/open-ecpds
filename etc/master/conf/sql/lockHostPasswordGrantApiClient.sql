#menu "ECpdsBase"
#name "lockHostPasswordGrantApiClient"
#group "select"
#timeout "5"
#prompt "client;Client;;"
#bind "client;STRING"
SELECT APU_SECRET_HASH, APU_ACTIVE FROM API_CLIENT WHERE APU_ID=:client FOR UPDATE
