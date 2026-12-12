#menu "ECpdsBase"
#name "setHostPasswordApprovalProbe"
#group "update"
#timeout "5"
#prompt "host;Host;;"
#bind "host;LONG"
#prompt "reference;Reference;;"
#bind "reference;STRING"
#prompt "revision;Revision;;"
#bind "revision;STRING"
INSERT INTO HOST_PASSWORD_APPROVAL_PROBE (HOS_NAME,HPR_REF,HAP_REV) VALUES (:host,:reference,:revision)
ON DUPLICATE KEY UPDATE HAP_REV=VALUES(HAP_REV)
