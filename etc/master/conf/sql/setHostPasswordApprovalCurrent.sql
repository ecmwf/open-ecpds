#menu "ECpdsBase"
#name "setHostPasswordApprovalCurrent"
#group "update"
#timeout "5"
#prompt "host;Host;;"
#bind "host;LONG"
#prompt "revision;Revision;;"
#bind "revision;STRING"
INSERT INTO HOST_PASSWORD_APPROVAL_CURRENT (HOS_NAME,HAP_REV) VALUES (:host,:revision)
ON DUPLICATE KEY UPDATE HAP_REV=VALUES(HAP_REV)
