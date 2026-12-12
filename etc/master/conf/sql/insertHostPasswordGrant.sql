#menu "ECpdsBase"
#name "insertHostPasswordGrant"
#group "update"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
#prompt "user;User;;"
#bind "user;STRING"
INSERT INTO HOST_PASSWORD_ROTATION_GRANT (DES_NAME,WEU_ID) VALUES (:destination,:user)
