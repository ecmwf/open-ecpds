##
## References
##
#menu "ECpdsBase"
#name "updateDelayNotice"
#group "update"

##
## Variable(s)
##
#prompt "ref;Reference;;"
#bind "ref;STRING"
#prompt "version;Expected version;;"
#bind "version;INTEGER"
#prompt "status;Status;;"
#bind "status;STRING"
#prompt "content;JSON content;;"
#bind "content;STRING"
##
## Request(s)
##
UPDATE DELAY_NOTICE SET DLN_STATUS=:status, DLN_CONTENT=:content, DLN_UPDATED_AT=NOW(), DLN_VERSION=DLN_VERSION+1
 WHERE DLN_REF=:ref AND DLN_VERSION=:version
