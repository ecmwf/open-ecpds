#menu "ECpdsBase"
#name "listPersonalTokens"
#group "select"
#timeout "5"
#prompt "owner;Authenticated owner;;"
#bind "owner;STRING"
SELECT * FROM PERSONAL_TOKEN WHERE PAT_OWNER=:owner ORDER BY PAT_CREATED DESC LIMIT 100
