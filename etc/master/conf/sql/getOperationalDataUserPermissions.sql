#menu "ECpdsBase"
#name "getOperationalDataUserPermissions"
#group "select"
#timeout "5"
#prompt "user;Data user;;"
#bind "user;STRING"
SELECT OPE_NAME FROM INCOMING_PERMISSION WHERE INU_ID = :user ORDER BY OPE_NAME LIMIT 101
