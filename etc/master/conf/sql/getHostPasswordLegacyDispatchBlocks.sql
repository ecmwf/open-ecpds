#menu "ECpdsBase"
#name "getHostPasswordLegacyDispatchBlocks"
#group "select"
#timeout "5"
#prompt "hosts;Host IDs (collection);;"
#bind "hosts;LONG_LIST"
SELECT active.HOS_NAME AS host_id
FROM HOST_PASSWORD_ACTIVE active
WHERE active.HOS_NAME IN (:hosts)
