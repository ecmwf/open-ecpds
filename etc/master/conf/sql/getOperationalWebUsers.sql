#menu "ECpdsBase"
#name "getOperationalWebUsers"
#group "select"
#timeout "5"
#prompt "search;Part of the identifier or name (empty for any);;"
#prompt "category;Category name (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "category;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT U.WEU_ID,U.WEU_NAME,U.WEU_ACTIVE,U.WEU_LAST_LOGIN,
  (SELECT GROUP_CONCAT(C.CAT_NAME ORDER BY C.CAT_NAME SEPARATOR ',') FROM WEU_CAT W JOIN CATEGORY C ON C.CAT_ID=W.CAT_ID WHERE W.WEU_ID=U.WEU_ID) AS CATEGORIES
FROM WEB_USER U
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(U.WEU_ID))>0 OR LOCATE(LOWER(:search),LOWER(U.WEU_NAME))>0)
  AND (:enabled<0 OR U.WEU_ACTIVE=:enabled)
  AND (:category='' OR EXISTS (SELECT 1 FROM WEU_CAT W2 JOIN CATEGORY C2 ON C2.CAT_ID=W2.CAT_ID WHERE W2.WEU_ID=U.WEU_ID AND C2.CAT_NAME=:category))
ORDER BY U.WEU_ID
LIMIT :offset,:limit
