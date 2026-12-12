#menu "ECpdsBase"
#name "getHostPasswordDestinationVisibility"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT DES_NAME FROM DESTINATION
WHERE DES_NAME=:destination AND host_password_destination_visible(:user, DES_NAME)=1
