#menu "ECpdsBase"
#name "getOperationalDataUserDestinations"
#group "select"
#timeout "5"
#prompt "user;Data user;;"
#bind "user;STRING"
SELECT D.DES_NAME, D.DES_ACTIVE, D.STA_CODE
FROM INCOMING_ASSOCIATION A JOIN DESTINATION D ON D.DES_NAME = A.DES_NAME
WHERE A.INU_ID = :user
ORDER BY D.DES_NAME
LIMIT 101
