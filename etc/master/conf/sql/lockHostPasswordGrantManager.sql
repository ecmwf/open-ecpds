#menu "ECpdsBase"
#name "lockHostPasswordGrantManager"
#group "select"
#timeout "5"
#prompt "user;User;;"
#bind "user;STRING"
SELECT W.CAT_ID FROM WEU_CAT W JOIN CAT_URL C ON C.CAT_ID=W.CAT_ID
JOIN WEB_USER U ON U.WEU_ID=W.WEU_ID
WHERE W.WEU_ID=:user AND U.WEU_ACTIVE=1 AND C.URL_NAME='/do/user/rotationGrants/'
LIMIT 1 FOR UPDATE
