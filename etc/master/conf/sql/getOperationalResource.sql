#menu "ECpdsBase"
#name "getOperationalResource"
#group "select"
#timeout "3"
#prompt "subject;Authenticated local account;;"
#prompt "path;Canonical Monitor resource path;;"
#bind "subject;STRING"
#bind "path;STRING"
SELECT EXISTS (
  SELECT 1 FROM CAT_URL C
  JOIN CATEGORY K ON K.CAT_ID=C.CAT_ID AND K.CAT_ACTIVE<>0
  JOIN WEU_CAT W ON W.CAT_ID=C.CAT_ID
  JOIN WEB_USER U ON U.WEU_ID=W.WEU_ID AND U.WEU_ACTIVE<>0
  WHERE C.URL_NAME=R.URL_NAME AND W.WEU_ID=:subject
) AS PERMITTED
FROM URL R
WHERE R.URL_NAME=:path
   OR (RIGHT(R.URL_NAME,1)='/' AND LEFT(:path,CHAR_LENGTH(R.URL_NAME))=R.URL_NAME
       AND EXISTS (SELECT 1 FROM CAT_URL C WHERE C.URL_NAME=R.URL_NAME))
ORDER BY CHAR_LENGTH(R.URL_NAME) DESC
LIMIT 1
