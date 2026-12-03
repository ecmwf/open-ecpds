#menu "ECpdsBase"
#name "getOperationalEventAdmissionStatistics"
#group "select"
#timeout "5"
#prompt "owner;Raw UTF-8 Master journal owner;;"
#bind "owner;STRING"
#prompt "limit;Maximum rows to inspect;;"
#bind "limit;INTEGER"
SELECT COUNT(*) AS PENDING_COUNT, COALESCE(SUM(PAYLOAD_BYTES),0) AS PAYLOAD_BYTES,
 MIN(OEV_CREATED_AT) AS OLDEST_ADMISSION FROM (
 SELECT OCTET_LENGTH(OEV_PAYLOAD) AS PAYLOAD_BYTES, OEV_CREATED_AT
 FROM OPERATIONAL_EVENT WHERE OEV_OWNER=:owner
 ORDER BY OEV_SEQUENCE LIMIT :limit
 ) AS JOURNAL_SAMPLE
