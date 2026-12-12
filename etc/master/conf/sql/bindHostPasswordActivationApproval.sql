#menu "ECpdsBase"
#name "bindHostPasswordActivationApproval"
#group "update"
#timeout "5"
#prompt "host;Host;;"
#bind "host;LONG"
#prompt "reference;Reference;;"
#bind "reference;STRING"
#prompt "revision;Revision;;"
#bind "revision;STRING"
#prompt "endpoint;Endpoint;;"
#bind "endpoint;STRING"
UPDATE HOST_PASSWORD_ACTIVATION SET HPA_APPROVAL_REV=:revision
WHERE HOS_NAME=:host AND HPA_REF=:reference AND HPA_APPROVAL_REV IS NULL AND HPA_ENDPOINT=:endpoint
