#menu "ECpdsBase"
#name "purgePersonalTokens"
#group "update"
#timeout "5"
#prompt "owner;Authenticated owner;;"
#bind "owner;STRING"
#prompt "now;Current milliseconds;;"
#bind "now;LONG"
DELETE FROM PERSONAL_TOKEN WHERE PAT_OWNER=:owner AND (PAT_REVOKED<>0 OR PAT_EXPIRES<=:now)
