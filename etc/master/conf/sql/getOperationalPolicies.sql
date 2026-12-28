#menu "ECpdsBase"
#name "getOperationalPolicies"
#group "select"
#timeout "5"
#prompt "search;Part of the identifier or comment (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT P.INP_ID,P.INP_COMMENT,P.INP_ACTIVE,
  (SELECT COUNT(*) FROM POLICY_ASSOCIATION A WHERE A.INP_ID=P.INP_ID) AS DESTINATIONS,
  (SELECT COUNT(*) FROM POLICY_USER U WHERE U.INP_ID=P.INP_ID) AS USERS
FROM INCOMING_POLICY P
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(P.INP_ID))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(P.INP_COMMENT,'')))>0)
  AND (:enabled<0 OR P.INP_ACTIVE=:enabled)
ORDER BY P.INP_ID
LIMIT :offset,:limit
