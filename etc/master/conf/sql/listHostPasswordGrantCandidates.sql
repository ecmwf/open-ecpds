#menu "ECpdsBase"
#name "listHostPasswordGrantCandidates"
#group "select"
#timeout "5"
#prompt "destination;Destination;;"
#bind "destination;STRING"
SELECT HOS_NAME FROM ASSOCIATION WHERE DES_NAME=:destination ORDER BY HOS_NAME
