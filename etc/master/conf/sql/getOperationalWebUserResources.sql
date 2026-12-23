#menu "ECpdsBase"
#name "getOperationalWebUserResources"
#group "select"
#timeout "5"
#prompt "user;Web user;;"
#bind "user;STRING"
SELECT DISTINCT X.URL_NAME
FROM WEU_CAT W JOIN CATEGORY C ON C.CAT_ID=W.CAT_ID JOIN CAT_URL X ON X.CAT_ID=C.CAT_ID
WHERE W.WEU_ID=:user AND C.CAT_ACTIVE=1
ORDER BY X.URL_NAME
LIMIT 301
