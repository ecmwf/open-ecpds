#menu "ECpdsBase"
#name "getOperationalHostList"
#group "select"
#timeout "5"
#prompt "search;Part of the nickname or address (empty for any);;"
#prompt "type;Host type (empty for any);;"
#prompt "network;Network name (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "limit;Maximum rows;;"
#bind "search;STRING"
#bind "type;STRING"
#bind "network;STRING"
#bind "enabled;INTEGER"
#bind "limit;INTEGER"
SELECT H.HOS_NAME AS HOST_ID,H.HOS_NICKNAME,H.HOS_TYPE,H.HOS_ACTIVE,H.HOS_HOST,H.HOS_COMMENT,H.HOS_NETWORK_NAME,
  H.TME_NAME,(SELECT COUNT(*) FROM ASSOCIATION A WHERE A.HOS_NAME=H.HOS_NAME) AS DESTINATIONS
FROM HOST H
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(H.HOS_NICKNAME))>0 OR LOCATE(LOWER(:search),LOWER(H.HOS_HOST))>0)
  AND (:type='' OR H.HOS_TYPE=:type)
  AND (:network='' OR H.HOS_NETWORK_NAME=:network)
  AND (:enabled<0 OR H.HOS_ACTIVE=:enabled)
ORDER BY H.HOS_NICKNAME,H.HOS_NAME
LIMIT :limit
