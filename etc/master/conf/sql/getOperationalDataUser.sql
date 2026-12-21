#menu "ECpdsBase"
#name "getOperationalDataUser"
#group "select"
#timeout "5"
#prompt "user;Data user;;"
#bind "user;STRING"
SELECT INU_ID, INU_COMMENT, INU_ACTIVE, INU_LAST_LOGIN, INU_LAST_LOGIN_HOST, COU_ISO, INU_PORTAL_SERVICE
FROM INCOMING_USER
WHERE INU_ID = :user
