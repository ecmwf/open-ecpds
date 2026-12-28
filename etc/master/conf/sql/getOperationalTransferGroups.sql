#menu "ECpdsBase"
#name "getOperationalTransferGroups"
#group "select"
#timeout "5"
#prompt "search;Part of the name or comment (empty for any);;"
#prompt "enabled;1 enabled, 0 disabled, -1 any;;"
#prompt "offset;Rows to skip;;"
#prompt "limit;Maximum rows including the continuation row;;"
#bind "search;STRING"
#bind "enabled;INTEGER"
#bind "offset;INTEGER"
#bind "limit;INTEGER"
SELECT G.TRG_NAME,G.TRG_COMMENT,G.TRG_ACTIVE,G.TRG_REPLICATE,G.TRG_FILTER,G.TRG_BACKUP,G.TRG_VOLUME_COUNT,
  G.TRG_MIN_FILTERING_COUNT,G.TRG_MIN_REPLICATION_COUNT,G.TRG_CLUSTER_NAME,G.TRG_CLUSTER_WEIGHT,
  (SELECT COUNT(*) FROM TRANSFER_SERVER S WHERE S.TRG_NAME=G.TRG_NAME) AS MOVERS,
  (SELECT COUNT(*) FROM TRANSFER_SERVER S WHERE S.TRG_NAME=G.TRG_NAME AND S.TRS_ACTIVE=1) AS MOVERS_ENABLED,
  (SELECT GROUP_CONCAT(S.TRS_NAME ORDER BY S.TRS_NAME SEPARATOR ',') FROM TRANSFER_SERVER S WHERE S.TRG_NAME=G.TRG_NAME) AS MOVER_NAMES
FROM TRANSFER_GROUP G
WHERE (:search='' OR LOCATE(LOWER(:search),LOWER(G.TRG_NAME))>0 OR LOCATE(LOWER(:search),LOWER(IFNULL(G.TRG_COMMENT,'')))>0)
  AND (:enabled<0 OR G.TRG_ACTIVE=:enabled)
ORDER BY G.TRG_NAME
LIMIT :offset,:limit
