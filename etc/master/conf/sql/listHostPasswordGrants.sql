#menu "ECpdsBase"
#name "listHostPasswordGrants"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
SELECT DES_NAME FROM HOST_PASSWORD_ROTATION_GRANT WHERE WEU_ID=:user ORDER BY DES_NAME
