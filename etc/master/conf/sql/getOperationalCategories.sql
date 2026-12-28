#menu "ECpdsBase"
#name "getOperationalCategories"
#group "select"
#timeout "5"
#prompt "search;Part of the name or description (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT C.CAT_ID,C.CAT_NAME,C.CAT_DESCRIPTION,C.CAT_ACTIVE,
  (SELECT COUNT(*) FROM CAT_URL X WHERE X.CAT_ID=C.CAT_ID) AS RESOURCES,
  (SELECT COUNT(*) FROM WEU_CAT W WHERE W.CAT_ID=C.CAT_ID) AS WEB_USERS
FROM CATEGORY C
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(C.CAT_NAME))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(C.CAT_DESCRIPTION,'')))>0)
  AND (:enabled<0 OR C.CAT_ACTIVE=:enabled)
ORDER BY C.CAT_NAME
LIMIT :offset,:limit
