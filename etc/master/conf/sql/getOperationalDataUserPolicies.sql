#menu "ECpdsBase"
#name "getOperationalDataUserPolicies"
#group "select"
#timeout "5"
#prompt "user;Data user;;"
#bind "user;STRING"
SELECT P.INP_ID, P.INP_COMMENT, P.INP_ACTIVE
FROM POLICY_USER U JOIN INCOMING_POLICY P ON P.INP_ID = U.INP_ID
WHERE U.INU_ID = :user
ORDER BY P.INP_ID
LIMIT 51
