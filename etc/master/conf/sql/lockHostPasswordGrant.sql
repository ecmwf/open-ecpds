#menu "ECpdsBase"
#name "lockHostPasswordGrant"
#group "select"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
#prompt "user;User;;"
#bind "user;STRING"
SELECT WEU_ID FROM HOST_PASSWORD_ROTATION_GRANT
WHERE DES_NAME=:destination AND WEU_ID=:user FOR UPDATE
