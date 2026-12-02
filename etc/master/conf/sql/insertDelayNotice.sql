##
## References
##
#menu "ECpdsBase"
#name "insertDelayNotice"
#group "update"

##
## Variable(s)
##
#prompt "ref;Reference;;"
#bind "ref;STRING"
#prompt "status;Status;;"
#bind "status;STRING"
#prompt "createdBy;User;;"
#bind "createdBy;STRING"
#prompt "content;JSON content;;"
#bind "content;STRING"
##
## Request(s)
##
INSERT INTO DELAY_NOTICE (DLN_REF, DLN_STATUS, DLN_CREATED_AT, DLN_CREATED_BY, DLN_UPDATED_AT, DLN_VERSION, DLN_CONTENT)
 VALUES (:ref, :status, NOW(), :createdBy, NOW(), 1, :content)
