#menu "ECpdsBase"
#name "getOperationalSubject"
#group "select"
#timeout "3"
#prompt "subject;Authenticated local account;;"
#bind "subject;STRING"
SELECT WEU_ACTIVE, WEU_ENVIRONMENT FROM WEB_USER WHERE WEU_ID=:subject LIMIT 1
