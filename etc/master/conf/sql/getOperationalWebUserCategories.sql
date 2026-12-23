#menu "ECpdsBase"
#name "getOperationalWebUserCategories"
#group "select"
#timeout "5"
#prompt "user;Web user;;"
#bind "user;STRING"
SELECT C.CAT_ID,C.CAT_NAME,C.CAT_DESCRIPTION,C.CAT_ACTIVE,
  (SELECT COUNT(*) FROM CAT_URL X WHERE X.CAT_ID=C.CAT_ID) AS RESOURCES
FROM WEU_CAT W JOIN CATEGORY C ON C.CAT_ID=W.CAT_ID
WHERE W.WEU_ID=:user
ORDER BY C.CAT_NAME
LIMIT 101
