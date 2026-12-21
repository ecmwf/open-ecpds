#menu "ECpdsBase"
#name "getOperationalDestinationTraffic"
#group "select"
#timeout "5"
#prompt "destination;Authorized destination;;"
#prompt "since;First day, as yyyy-mm-dd;;"
#prompt "limit;Number of days;;"
#bind "destination;STRING"
#bind "since;STRING"
#bind "limit;INTEGER"
SELECT BAN_DATE AS DAY, SUM(BAN_BYTES) AS BYTES, SUM(BAN_DURATION) AS DURATION, SUM(BAN_FILES) AS FILES
FROM BANDWIDTH
WHERE DES_NAME = :destination AND BAN_DATE >= :since
GROUP BY BAN_DATE
ORDER BY BAN_DATE DESC
LIMIT :limit
