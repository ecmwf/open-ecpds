#menu "ECpdsBase"
#name "getOperationalWebUser"
#group "select"
#timeout "5"
#prompt "user;Web user;;"
#bind "user;STRING"
SELECT WEU_ID,WEU_NAME,WEU_ACTIVE,WEU_LAST_LOGIN,WEU_ENVIRONMENT
FROM WEB_USER
WHERE WEU_ID=:user
