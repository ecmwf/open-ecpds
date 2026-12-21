#menu "ECpdsBase"
#name "getOperationalChangeLog"
#group "select"
#timeout "5"
#prompt "destination;Authorized destination;;"
#prompt "since;Start of the period in milliseconds;;"
#prompt "limit;Number of changes;;"
#bind "destination;STRING"
#bind "since;LONG"
#bind "limit;INTEGER"
SELECT CHL_ID, WEU_ID, CHL_TIME, CHL_KEY_NAME, CHL_KEY_VALUE, CHL_OLD_OBJECT, CHL_NEW_OBJECT
FROM CHANGE_LOG
WHERE CHL_TIME >= :since
  AND ((CHL_KEY_NAME = 'DES_NAME' AND CHL_KEY_VALUE = :destination)
    OR (CHL_KEY_NAME = 'HOS_NAME' AND CHL_KEY_VALUE IN (
      SELECT CAST(A.HOS_NAME AS CHAR CHARACTER SET latin1) COLLATE latin1_bin FROM ASSOCIATION A WHERE A.DES_NAME = :destination
      UNION
      SELECT CAST(D.HOS_NAME_FOR_SOURCE AS CHAR CHARACTER SET latin1) COLLATE latin1_bin FROM DESTINATION D
        WHERE D.DES_NAME = :destination AND D.HOS_NAME_FOR_SOURCE IS NOT NULL)))
ORDER BY CHL_TIME DESC, CHL_ID DESC
LIMIT :limit
