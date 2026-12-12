#menu "ECpdsBase"
#name "deleteHostPasswordGrant"
#group "update"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
#prompt "user;User;;"
#bind "user;STRING"
DELETE FROM HOST_PASSWORD_ROTATION_GRANT WHERE DES_NAME=:destination AND WEU_ID=:user
