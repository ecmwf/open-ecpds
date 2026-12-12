#menu "ECpdsBase"
#name "touchApiClientLastUsed"
#group "update"
#timeout "5"
#prompt "client;Client;;"
#bind "client;STRING"
#prompt "used;Used;;"
#bind "used;LONG"
UPDATE API_CLIENT SET APU_LAST_USED=:used WHERE APU_ID=:client
