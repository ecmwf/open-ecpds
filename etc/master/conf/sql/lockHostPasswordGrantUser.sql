#menu "ECpdsBase"
#name "lockHostPasswordGrantUser"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
SELECT WEU_ID FROM WEB_USER WHERE WEU_ID=:user FOR UPDATE
