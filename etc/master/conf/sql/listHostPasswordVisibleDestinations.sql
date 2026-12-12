#menu "ECpdsBase"
#name "listHostPasswordVisibleDestinations"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
SELECT DES_NAME FROM DESTINATION
WHERE host_password_destination_visible(:user, DES_NAME)=1
ORDER BY DES_NAME
