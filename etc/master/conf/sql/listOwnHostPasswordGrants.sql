#menu "ECpdsBase"
#name "listOwnHostPasswordGrants"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
SELECT G.DES_NAME FROM HOST_PASSWORD_ROTATION_GRANT G JOIN WEB_USER U ON U.WEU_ID=G.WEU_ID
WHERE G.WEU_ID=:user AND U.WEU_ACTIVE=1
  AND host_password_destination_visible(G.WEU_ID,G.DES_NAME)=1
ORDER BY G.DES_NAME
