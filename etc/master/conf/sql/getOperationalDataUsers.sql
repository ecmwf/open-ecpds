#menu "ECpdsBase"
#name "getOperationalDataUsers"
#group "select"
#timeout "5"
#prompt "search;Part of the identifier or comment (empty for any);;"
#prompt "country;Country code (empty for any);;"
#prompt "destination;Destination the user is associated with (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "country;STRING"
#bind "destination;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT U.INU_ID,U.INU_COMMENT,U.INU_ACTIVE,U.INU_LAST_LOGIN,U.COU_ISO,U.INU_PORTAL_SERVICE,
  (SELECT COUNT(*) FROM INCOMING_ASSOCIATION A WHERE A.INU_ID=U.INU_ID) AS DESTINATIONS
FROM INCOMING_USER U
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(U.INU_ID))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(U.INU_COMMENT,'')))>0)
  AND (:country='' OR U.COU_ISO=:country)
  AND (:enabled<0 OR U.INU_ACTIVE=:enabled)
  AND (:destination='' OR EXISTS (SELECT 1 FROM INCOMING_ASSOCIATION B WHERE B.INU_ID=U.INU_ID AND B.DES_NAME=:destination))
ORDER BY U.INU_ID
LIMIT :offset,:limit
