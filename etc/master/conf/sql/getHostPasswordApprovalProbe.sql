#menu "ECpdsBase"
#name "getHostPasswordApprovalProbe"
#group "select"
#timeout "5"
#prompt "host;Host;;"
#bind "host;LONG"
#prompt "reference;Reference;;"
#bind "reference;STRING"
SELECT HAP_REV FROM HOST_PASSWORD_APPROVAL_PROBE
WHERE HOS_NAME=:host AND HPR_REF=:reference FOR UPDATE
