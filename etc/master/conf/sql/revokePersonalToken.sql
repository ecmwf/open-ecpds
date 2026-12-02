#menu "ECpdsBase"
#name "revokePersonalToken"
#group "update"
#timeout "5"
#prompt "owner;Authenticated owner;;"
#bind "owner;STRING"
#prompt "id;Token selector;;"
#bind "id;STRING"
UPDATE PERSONAL_TOKEN SET PAT_REVOKED=1 WHERE PAT_OWNER=:owner AND PAT_ID=:id AND PAT_REVOKED=0
